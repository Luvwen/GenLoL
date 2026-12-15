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

    private HttpResponse<String> actualizar(String region, String riotId, String... cabeceras) throws Exception {
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/perfiles/" + region + "/" + riotId + "/actualizar"))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (cabeceras.length > 0) {
            pedido.headers(cabeceras);
        }
        return http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Ids de la más nueva a la más vieja, como los devuelve Riot: índices desde+cantidad-1 .. desde. */
    private static List<String> ids(int prefijo, int desde, int cantidad) {
        return IntStream.range(0, cantidad).map(i -> desde + cantidad - 1 - i)
                .mapToObj(i -> String.format("LA2_%02d%03d", prefijo, i)).toList();
    }

    private static String lista(List<String> ids) {
        return ids.stream().map(id -> "\"" + id + "\"").reduce((a, b) -> a + "," + b).map(s -> "[" + s + "]").orElse("[]");
    }

    private void detalles(String puuid, List<String> ids) {
        for (String id : ids) {
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(PartidasDePrueba.json(id, puuid, 420, 10))));
        }
    }

    /** Lo que Riot devuelve como últimas Partidas del Perfil (el stub más reciente gana). */
    private void ultimas(String puuid, List<String> ids) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson(lista(ids))));
    }

    /** Importa el Perfil (Partidas 0..n-1) y deja vencido el cooldown inicial. */
    private long perfilImportado(String nombre, String puuid, int prefijo, int cantidad) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        List<String> iniciales = ids(prefijo, 0, cantidad);
        ultimas(puuid, iniciales);
        detalles(puuid, iniciales);
        long id = importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2).perfilId();
        vencerCooldown(id);
        return id;
    }

    private void vencerCooldown(long perfilId) {
        jdbc.update("UPDATE perfil SET actualizable_desde = now() - interval '1 second' WHERE id = ?", perfilId);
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
        List<String> todas = ids(31, 0, 5);
        detalles("puuid-alfa", todas);
        ultimas("puuid-alfa", todas);
        riot.resetRequests();

        var respuesta = actualizar("la2", "Alfa-LAS");

        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.body()).contains("\"partidasNuevas\":2").contains("\"proximaActualizacion\"");
        assertThat(partidasDe(perfil)).isEqualTo(5);
        assertThat(segundosDeCooldown(perfil)).isBetween(295L, 300L);
        // Tope de 20 y solo se piden el detalle y la cronología de las 2 que faltaban.
        riot.verify(getRequestedFor(urlEqualTo("/lol/match/v5/matches/by-puuid/puuid-alfa/ids?start=0&count=20")));
        riot.verify(2, getRequestedFor(urlPathMatching("/lol/match/v5/matches/LA2_[0-9]+")));
        riot.verify(2, getRequestedFor(urlPathMatching("/lol/match/v5/matches/LA2_[0-9]+/timeline")));
    }

    @Test
    void repetirNoDuplica() throws Exception {
        long perfil = perfilImportado("Beta", "puuid-beta", 32, 3);
        List<String> todas = ids(32, 0, 5);
        detalles("puuid-beta", todas);
        ultimas("puuid-beta", todas);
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
    void unPerfilQueSoloEsParticipanteDa404() throws Exception {
        // Creado al importar la Partida de otro: su Riot ID puede ser viejo y su cuenta no se validó.
        jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES ('puuid-solito', 'la2', 'Solito', 'LAS')");
        riot.resetRequests();

        assertThat(actualizar("la2", "Solito-LAS").statusCode()).isEqualTo(404);
        riot.verify(0, getRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void parametrosInvalidosDan400ConProblemJson() throws Exception {
        assertThat(actualizar("xx9", "Alfa-LAS").statusCode()).isEqualTo(400);
        assertThat(actualizar("la2", "SinTag").statusCode()).isEqualTo(400);
        var respuesta = actualizar("la2", "Nombre-TAGDEMASIADOLARGO");
        assertThat(respuesta.statusCode()).isEqualTo(400);
        assertThat(respuesta.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).contains("problem+json"));
    }

    @Test
    void unMetodoNoPermitidoDa405ConProblemJson() throws Exception {
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/perfiles/la2/Alfa-LAS/actualizar")).GET().build();

        var respuesta = http.send(pedido, HttpResponse.BodyHandlers.ofString());

        assertThat(respuesta.statusCode()).isEqualTo(405);
        assertThat(respuesta.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).contains("problem+json"));
    }

    @Test
    void siFallaRiotAMitadDa502YElReintentoNoPierdeNinguna() throws Exception {
        long perfil = perfilImportado("Epsi", "puuid-epsi", 35, 2);
        Instant ultimaAntes = jdbc.queryForObject("SELECT ultima_actualizacion FROM perfil WHERE id = ?", Instant.class, perfil);
        List<String> todas = ids(35, 0, 7); // 6 (la más nueva) .. 0
        detalles("puuid-epsi", todas);
        String rota = "LA2_35004";
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + rota)).willReturn(aResponse().withStatus(500)));
        ultimas("puuid-epsi", todas);

        var respuesta = actualizar("la2", "Epsi-LAS");

        assertThat(respuesta.statusCode()).isEqualTo(502);
        assertThat(respuesta.body()).doesNotContain("500").doesNotContain("riotgames");
        assertThat(respuesta.headers().firstValue("Retry-After")).isPresent();
        // Quedaron las más nuevas (6 y 5), cada una completa; la Actualización no se registró.
        assertThat(partidasDe(perfil)).isEqualTo(4);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM partida p WHERE p.riot_id LIKE 'LA2!_35%' ESCAPE '!'
                   AND (SELECT count(*) FROM participante x WHERE x.partida_id = p.id) <> 10""", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT ultima_actualizacion FROM perfil WHERE id = ?", Instant.class, perfil))
                .isEqualTo(ultimaAntes);
        assertThat(segundosDeCooldown(perfil)).isBetween(55L, 60L);

        var antesDelCooldown = actualizar("la2", "Epsi-LAS");
        assertThat(antesDelCooldown.statusCode()).isEqualTo(429);
        assertThat(Long.parseLong(antesDelCooldown.headers().firstValue("Retry-After").orElseThrow())).isLessThanOrEqualTo(60L);

        // Riot se recupera: el reintento completa el hueco (4, 3 y 2) aunque haya Partidas más nuevas guardadas.
        detalles("puuid-epsi", List.of(rota));
        vencerCooldown(perfil);
        var reintento = actualizar("la2", "Epsi-LAS");

        assertThat(reintento.statusCode()).isEqualTo(200);
        assertThat(reintento.body()).contains("\"partidasNuevas\":3");
        assertThat(partidasDe(perfil)).isEqualTo(7);
    }

    @Test
    void unaPartidaRecienteImportadaPorUnCompaneroNoDejaHuecos() throws Exception {
        long perfil = perfilImportado("Kapa", "puuid-kapa", 39, 2);
        // La Partida más nueva de Kapa entra por la importación de otro jugador.
        String compartida = "LA2_39009";
        // Lambda es el buscado y Kapa juega con él (reemplaza a uno de los otros 9).
        String json = PartidasDePrueba.json(compartida, "puuid-lambda", 420, 10).replace("\"la2-39009-j1\"", "\"puuid-kapa\"");
        assertThat(json).contains("puuid-kapa");
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + compartida)).willReturn(okJson(json)));
        ultimas("puuid-lambda", List.of(compartida));
        importacion.importarNuevas(perfil, "puuid-lambda", Plataforma.LA2);
        assertThat(partidasDe(perfil)).isEqualTo(3);
        // Entre su última Actualización y esa Partida, Kapa jugó otras 2.
        List<String> intermedias = ids(39, 2, 2);
        detalles("puuid-kapa", intermedias);
        List<String> todas = new ArrayList<>(List.of(compartida));
        todas.addAll(intermedias);
        todas.addAll(ids(39, 0, 2));
        ultimas("puuid-kapa", todas);

        var respuesta = actualizar("la2", "Kapa-LAS");

        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.body()).contains("\"partidasNuevas\":2");
        assertThat(partidasDe(perfil)).isEqualTo(5);
    }

    @Test
    void peticionesSimultaneasHacenUnaSolaImportacion() throws Exception {
        perfilImportado("Zeta", "puuid-zeta", 36, 1);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/puuid-zeta/ids?start=0&count=20"))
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
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                    .willReturn(okJson("[]").withFixedDelay(300)));
        }
        List<String> riotIds = List.of("Eta-LAS", "Teta-LAS");

        List<Integer> estados = simultaneas(2, i -> actualizar("la2", riotIds.get(i)).statusCode());

        assertThat(estados).containsExactly(200, 200);
    }

    @Test
    void corsPermitePostDesdeElFrontendYExponeRetryAfter() throws Exception {
        var preflight = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/perfiles/la2/Alfa-LAS/actualizar"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "http://localhost:5173").header("Access-Control-Request-Method", "POST").build();
        var respuesta = http.send(preflight, HttpResponse.BodyHandlers.ofString());
        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
        assertThat(respuesta.headers().firstValue("Access-Control-Allow-Credentials")).isEmpty();

        var real = actualizar("la2", "Nadie-LAS", "Origin", "http://localhost:5173");
        assertThat(real.headers().firstValue("Access-Control-Expose-Headers"))
                .hasValueSatisfying(v -> assertThat(v).containsIgnoringCase("Retry-After"));
    }

    @Test
    void corsRechazaPostDesdeOtrosOrigenes() throws Exception {
        var preflight = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/perfiles/la2/Alfa-LAS/actualizar"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "https://malicioso.example").header("Access-Control-Request-Method", "POST").build();

        var respuesta = http.send(preflight, HttpResponse.BodyHandlers.ofString());

        assertThat(respuesta.statusCode()).isEqualTo(403);
        assertThat(respuesta.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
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

    // --- rango (KAN-39) -----------------------------------------------------

    private void rango(String puuid, int lp) {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/" + puuid)).willReturn(okJson("""
                [{"queueType":"RANKED_SOLO_5x5","tier":"GOLD","rank":"II","leaguePoints":%d,"wins":30,"losses":25}]"""
                .formatted(lp))));
    }

    private List<Integer> lpRegistrados(long perfilId) {
        return jdbc.queryForList("SELECT lp FROM rango_registro WHERE perfil_id = ? ORDER BY id", Integer.class, perfilId);
    }

    @Test
    void laActualizacionRegistraElRangoSoloSiCambio() throws Exception {
        rango("puuid-rango-act", 45);
        long id = perfilImportado("RangoAct", "puuid-rango-act", 81, 2);

        assertThat(actualizar("la2", "RangoAct-LAS").statusCode()).isEqualTo(200);
        assertThat(lpRegistrados(id)).containsExactly(45);

        vencerCooldown(id);
        rango("puuid-rango-act", 62);
        riot.resetRequests();
        assertThat(actualizar("la2", "RangoAct-LAS").statusCode()).isEqualTo(200);

        assertThat(lpRegistrados(id)).containsExactly(45, 62);
        riot.verify(1, getRequestedFor(urlPathEqualTo("/lol/league/v4/entries/by-puuid/puuid-rango-act")));
    }

    @Test
    void unFalloDeLeagueNoRompeLaActualizacion() throws Exception {
        rango("puuid-rango-falla", 10);
        long id = perfilImportado("RangoFalla", "puuid-rango-falla", 82, 1);
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/puuid-rango-falla")).willReturn(aResponse().withStatus(500)));

        assertThat(actualizar("la2", "RangoFalla-LAS").statusCode()).isEqualTo(200);
        assertThat(lpRegistrados(id)).containsExactly(10);
    }

    // --- ícono y nivel desde Summoner-v4 (KAN-56) ---------------------------

    @Test
    void actualizarPideIconoYNivelYLaSegundaDentroDeLaVentanaNoLlama() throws Exception {
        String ruta = "/lol/summoner/v4/summoners/by-puuid/puuid-invocador";
        riot.stubFor(get(urlEqualTo(ruta)).willReturn(okJson("{\"profileIconId\":4568,\"summonerLevel\":312}")));
        long id = perfilImportado("Invocador", "puuid-invocador", 83, 1);
        // La búsqueda inicial ya consultó: se vence la ventana para que Actualizar consulte.
        jdbc.update("UPDATE perfil SET invocador_consultado_en = now() - interval '11 minutes' WHERE id = ?", id);
        riot.stubFor(get(urlEqualTo(ruta)).willReturn(okJson("{\"profileIconId\":5000,\"summonerLevel\":313}")));
        riot.resetRequests();

        assertThat(actualizar("la2", "Invocador-LAS").statusCode()).isEqualTo(200);
        vencerCooldown(id);
        assertThat(actualizar("la2", "Invocador-LAS").statusCode()).isEqualTo(200);

        riot.verify(1, getRequestedFor(urlEqualTo(ruta)));
        assertThat(jdbc.queryForMap("SELECT icono_id, nivel_invocador FROM perfil WHERE id = ?", id))
                .containsEntry("icono_id", 5000).containsEntry("nivel_invocador", 313);
    }
}
