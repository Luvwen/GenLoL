package com.genlol.api.ingesta;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Actualización a demanda por HTTP: Riot falso (WireMock) + Postgres real (Testcontainers). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ActualizacionIT {

    /** gameStartTimestamp de PartidasDePrueba, en segundos. */
    private static final long INICIO_PARTIDAS = 1767225600L;

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void riotFalso(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.backoff-inicial", () -> "1ms");
        registro.add("genlol.riot.cliente.backoff-maximo", () -> "5ms");
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        registro.add("genlol.riot.cliente.fallas-para-abrir-circuito", () -> "1000");
        // El tope global se prueba en unitarios; acá no debe interferir entre tests.
        registro.add("genlol.ingesta.actualizaciones-por-minuto", () -> "100");
    }

    @LocalServerPort
    int port;

    @Autowired
    ImportacionService importacion;

    @Autowired
    IngestaRepositorio repositorio;

    @Autowired
    IngestaProperties props;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationContext contexto;

    private final HttpClient http = HttpClient.newHttpClient();

    // --- helpers -----------------------------------------------------------

    private HttpResponse<String> actualizar(String region, String riotId) throws Exception {
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/perfiles/" + region + "/" + riotId + "/actualizar"))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        return http.send(pedido, HttpResponse.BodyHandlers.ofString());
    }

    private static List<String> ids(int prefijo, int desde, int cantidad) {
        return IntStream.range(desde, desde + cantidad).mapToObj(i -> String.format("LA2_%02d%03d", prefijo, i)).toList();
    }

    private static String lista(List<String> ids) {
        return ids.stream().map(id -> "\"" + id + "\"").reduce((a, b) -> a + "," + b).map(s -> "[" + s + "]").orElse("[]");
    }

    private void detalles(String puuid, List<String> ids) {
        for (String id : ids) {
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(PartidasDePrueba.json(id, puuid, 420, 10))));
        }
    }

    /** Importa el Perfil (Partidas 0..n-1) y deja vencido el cooldown inicial. */
    private long perfilImportado(String nombre, String puuid, int prefijo, int cantidad) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        List<String> iniciales = ids(prefijo, 0, cantidad);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson(lista(iniciales))));
        detalles(puuid, iniciales);
        long id = importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2).perfilId();
        vencerCooldown(id);
        return id;
    }

    private void vencerCooldown(long perfilId) {
        jdbc.update("UPDATE perfil SET actualizable_desde = now() - interval '1 second' WHERE id = ?", perfilId);
    }

    /** Riot devuelve como nuevas las Partidas dadas (más la última ya guardada, por startTime inclusivo). */
    private void nuevas(String puuid, List<String> idsDevueltos) {
        riot.stubFor(get(urlPathEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids")).atPriority(1)
                .willReturn(okJson(lista(idsDevueltos))));
    }

    private int partidasDe(long perfilId) {
        return jdbc.queryForObject("SELECT count(*) FROM participante WHERE perfil_id = ?", Integer.class, perfilId);
    }

    private long segundosDeCooldown(long perfilId) {
        return jdbc.queryForObject("SELECT CEIL(EXTRACT(EPOCH FROM actualizable_desde - now()))::bigint FROM perfil WHERE id = ?",
                Long.class, perfilId);
    }

    // --- tests -------------------------------------------------------------

    @Test
    void importaSoloLasNuevasYDevuelveCantidadYProximaFecha() throws Exception {
        long perfil = perfilImportado("Alfa", "puuid-alfa", 31, 3);
        List<String> nuevas = ids(31, 3, 2);
        detalles("puuid-alfa", nuevas);
        nuevas("puuid-alfa", List.of(nuevas.get(1), nuevas.get(0), "LA2_31002"));

        var respuesta = actualizar("la2", "Alfa-LAS");

        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.body()).contains("\"partidasNuevas\":2").contains("\"proximaActualizacion\"");
        assertThat(partidasDe(perfil)).isEqualTo(5);
        assertThat(segundosDeCooldown(perfil)).isBetween(295L, 300L);
        // Pide desde la última Partida guardada y con tope de 20.
        riot.verify(getRequestedFor(urlEqualTo("/lol/match/v5/matches/by-puuid/puuid-alfa/ids?start=0&count=20&startTime="
                + INICIO_PARTIDAS)));
    }

    @Test
    void repetirNoDuplica() throws Exception {
        long perfil = perfilImportado("Beta", "puuid-beta", 32, 3);
        List<String> nuevas = ids(32, 3, 2);
        detalles("puuid-beta", nuevas);
        nuevas("puuid-beta", nuevas);
        assertThat(actualizar("la2", "Beta-LAS").statusCode()).isEqualTo(200);
        vencerCooldown(perfil);

        var respuesta = actualizar("la2", "beta-las");

        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.body()).contains("\"partidasNuevas\":0");
        assertThat(partidasDe(perfil)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM partida WHERE riot_id LIKE 'LA2!_32%' ESCAPE '!'", Integer.class))
                .isEqualTo(5);
    }

    @Test
    void dentroDelCooldownResponde429SinLlamarARiot() throws Exception {
        perfilImportado("Gama", "puuid-gama", 33, 2);
        nuevas("puuid-gama", List.of());
        assertThat(actualizar("la2", "Gama-LAS").statusCode()).isEqualTo(200);
        riot.resetRequests();

        var respuesta = actualizar("la2", "Gama-LAS");

        assertThat(respuesta.statusCode()).isEqualTo(429);
        assertThat(respuesta.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).contains("problem+json"));
        assertThat(Long.parseLong(respuesta.headers().firstValue("Retry-After").orElseThrow())).isBetween(295L, 300L);
        riot.verify(0, getRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void elCooldownVieneDeLaBaseYSobreviveAUnReinicio() throws Exception {
        long perfil = perfilImportado("Delta", "puuid-delta", 34, 1);
        nuevas("puuid-delta", List.of());
        assertThat(actualizar("la2", "Delta-LAS").statusCode()).isEqualTo(200);
        riot.resetRequests();

        // Una instancia nueva (como tras reiniciar la API) no tiene estado en memoria.
        var otraInstancia = new ActualizacionService(repositorio, importacion, props);

        assertThatThrownBy(() -> otraInstancia.actualizar(Plataforma.LA2, RiotId.parsear("Delta#LAS")))
                .isInstanceOf(IngestaException.EnEspera.class);
        riot.verify(0, getRequestedFor(urlPathMatching(".*")));
        assertThat(segundosDeCooldown(perfil)).isPositive();
    }

    @Test
    void perfilInexistenteDa404SinLlamarARiotNiCrearNada() throws Exception {
        riot.resetRequests();
        int perfilesAntes = jdbc.queryForObject("SELECT count(*) FROM perfil", Integer.class);

        var respuesta = actualizar("la2", "Nadie-LAS");

        assertThat(respuesta.statusCode()).isEqualTo(404);
        assertThat(respuesta.body()).doesNotContain("Exception");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM perfil", Integer.class)).isEqualTo(perfilesAntes);
        riot.verify(0, getRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void parametrosInvalidosDan400() throws Exception {
        assertThat(actualizar("xx9", "Alfa-LAS").statusCode()).isEqualTo(400);
        assertThat(actualizar("la2", "SinTag").statusCode()).isEqualTo(400);
        assertThat(actualizar("la2", "Nombre-TAGDEMASIADOLARGO").statusCode()).isEqualTo(400);
    }

    @Test
    void siFallaRiotDa502ConDatosConsistentesYCooldownCorto() throws Exception {
        long perfil = perfilImportado("Epsi", "puuid-epsi", 35, 2);
        Instant ultimaAntes = jdbc.queryForObject("SELECT ultima_actualizacion FROM perfil WHERE id = ?", Instant.class, perfil);
        List<String> nuevas = ids(35, 2, 3);
        detalles("puuid-epsi", nuevas);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + nuevas.get(1))).willReturn(aResponse().withStatus(500)));
        nuevas("puuid-epsi", nuevas);

        var respuesta = actualizar("la2", "Epsi-LAS");

        assertThat(respuesta.statusCode()).isEqualTo(502);
        assertThat(respuesta.body()).doesNotContain("500").doesNotContain("riotgames");
        assertThat(respuesta.headers().firstValue("Retry-After")).isPresent();
        // Cada Partida es su propia transacción: las guardadas quedan completas (10 Participantes).
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM partida p WHERE p.riot_id LIKE 'LA2!_35%' ESCAPE '!'
                   AND (SELECT count(*) FROM participante x WHERE x.partida_id = p.id) <> 10""", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT ultima_actualizacion FROM perfil WHERE id = ?", Instant.class, perfil))
                .isEqualTo(ultimaAntes);
        assertThat(segundosDeCooldown(perfil)).isBetween(55L, 60L);

        var reintento = actualizar("la2", "Epsi-LAS");
        assertThat(reintento.statusCode()).isEqualTo(429);
        assertThat(Long.parseLong(reintento.headers().firstValue("Retry-After").orElseThrow())).isLessThanOrEqualTo(60L);
    }

    @Test
    void peticionesSimultaneasHacenUnaSolaImportacion() throws Exception {
        perfilImportado("Zeta", "puuid-zeta", 36, 1);
        riot.stubFor(get(urlPathEqualTo("/lol/match/v5/matches/by-puuid/puuid-zeta/ids")).atPriority(1)
                .willReturn(okJson("[]").withFixedDelay(300)));
        riot.resetRequests();

        List<Integer> estados = simultaneas(6, () -> actualizar("la2", "Zeta-LAS").statusCode());

        assertThat(estados).filteredOn(e -> e == 200).hasSize(1);
        assertThat(estados).filteredOn(e -> e == 429).hasSize(5);
        riot.verify(1, getRequestedFor(urlPathEqualTo("/lol/match/v5/matches/by-puuid/puuid-zeta/ids")));
    }

    @Test
    void perfilesDistintosNoSeBloquean() throws Exception {
        perfilImportado("Eta", "puuid-eta", 37, 1);
        perfilImportado("Teta", "puuid-teta", 38, 1);
        for (String puuid : List.of("puuid-eta", "puuid-teta")) {
            riot.stubFor(get(urlPathEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids")).atPriority(1)
                    .willReturn(okJson("[]").withFixedDelay(300)));
        }
        List<String> riotIds = List.of("Eta-LAS", "Teta-LAS");

        List<Integer> estados = simultaneas(2, i -> actualizar("la2", riotIds.get(i)).statusCode());

        assertThat(estados).containsExactly(200, 200);
    }

    @Test
    void noHayJobsProgramadosNiJobRunr() {
        assertThat(contexto.getBeanNamesForType(ScheduledAnnotationBeanPostProcessor.class)).isEmpty();
        assertThatThrownBy(() -> Class.forName("org.jobrunr.scheduling.JobScheduler"))
                .isInstanceOf(ClassNotFoundException.class);
    }

    // --- concurrencia ------------------------------------------------------

    interface Tarea {
        int correr(int indice) throws Exception;
    }

    interface TareaSimple {
        int correr() throws Exception;
    }

    private List<Integer> simultaneas(int n, TareaSimple tarea) throws Exception {
        return simultaneas(n, i -> tarea.correr());
    }

    private List<Integer> simultaneas(int n, Tarea tarea) throws Exception {
        var largada = new CountDownLatch(1);
        try (var hilos = Executors.newFixedThreadPool(n)) {
            List<Future<Integer>> futuros = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int indice = i;
                futuros.add(hilos.submit(() -> {
                    largada.await();
                    return tarea.correr(indice);
                }));
            }
            largada.countDown();
            List<Integer> estados = new ArrayList<>();
            for (var futuro : futuros) {
                estados.add(futuro.get());
            }
            return estados;
        }
    }
}
