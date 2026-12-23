package com.genlol.api.campeones;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import com.genlol.api.TestcontainersConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Los ítems de las estadísticas (KAN-108) de punta a punta, con Postgres real y un Data Dragon falso. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class ItemsIT {

    private static final AtomicInteger PARTIDAS = new AtomicInteger();
    private static final String VERSIONES = "/api/versions.json";

    @RegisterExtension
    static WireMockExtension ddragon = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registro) {
        registro.add("genlol.campeones.items.url-base", ddragon::baseUrl);
    }

    private static final class Reloj extends Clock {
        private volatile Instant ahora = Instant.parse("2026-12-23T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }

        void avanzar(Duration cuanto) {
            ahora = ahora.plus(cuanto);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    CatalogoItemsService catalogo;

    private final Reloj reloj = new Reloj();
    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    /** Cada test arranca sin copia del catálogo y con su propio reloj. */
    @BeforeEach
    void olvidarElCatalogo() {
        ReflectionTestUtils.setField(catalogo, "copia", null);
        ReflectionTestUtils.setField(catalogo, "vence", Instant.MIN);
        ReflectionTestUtils.setField(catalogo, "noAntes", Instant.MIN);
        ReflectionTestUtils.setField(catalogo, "reloj", reloj);
    }

    private static void ddragonBien(int demora) {
        ddragon.stubFor(get(urlEqualTo(VERSIONES))
                .willReturn(okJson("[\"16.24.1\"]").withFixedDelay(demora)));
        ddragon.stubFor(get(urlEqualTo(CatalogoItemsClienteTest.ITEMS))
                .willReturn(okJson(CatalogoItemsClienteTest.recorte())));
    }

    private static int descargas() {
        return ddragon.findAll(getRequestedFor(urlEqualTo(VERSIONES))).size();
    }

    /** Eventos como {@code segundo:item}; con un {@code -} adelante del ítem, es una venta. Nulo = sin build. */
    private static String[] arreglos(String eventos) {
        List<String> segundos = new ArrayList<>();
        List<String> items = new ArrayList<>();
        List<String> ventas = new ArrayList<>();
        for (String evento : eventos.split(" ")) {
            String[] partes = evento.split(":");
            segundos.add(partes[0]);
            items.add(partes[1].replace("-", ""));
            ventas.add(String.valueOf(partes[1].startsWith("-")));
        }
        return new String[] {"{" + String.join(",", segundos) + "}", "{" + String.join(",", items) + "}",
                "{" + String.join(",", ventas) + "}"};
    }

    private void muestreada(int campeon, String region, String tier, boolean gano, String eventos) {
        muestreada("ITEMS_M" + PARTIDAS.incrementAndGet(), campeon, region, tier, gano, eventos);
    }

    private void muestreada(String riotId, int campeon, String region, String tier, boolean gano, String eventos) {
        long partida = jdbc.queryForObject("INSERT INTO muestra_partida (riot_id, region_codigo, dia, parche) "
                + "VALUES (?, ?, DATE '2026-12-01', '16.24') RETURNING id", Long.class,
                riotId, region);
        String[] a = eventos == null ? new String[3] : arreglos(eventos);
        jdbc.update("INSERT INTO muestra_participante (muestra_partida_id, campeon_id, rol, gano, tier_codigo, "
                + "evento_segundos, evento_items, evento_ventas) VALUES (?, ?, 'MIDDLE', ?, ?, CAST(? AS integer[]), "
                + "CAST(? AS integer[]), CAST(? AS boolean[]))", partida, campeon, gano, tier, a[0], a[1], a[2]);
    }

    /** Devuelve el id de Riot de la Partida. */
    private String guardada(int campeon, boolean gano, boolean remake, String eventos) {
        int numero = PARTIDAS.incrementAndGet();
        String prefijo = "camp-items-" + numero + "-";
        jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) "
                + "SELECT ? || i, 'la2', 'Oculto items', 'CAMP' FROM generate_series(0, 9) i", prefijo);
        // En una transacción: el trigger diferido exige los 10 Participantes al confirmar.
        tx.executeWithoutResult(estado -> {
            long partida = jdbc.queryForObject("INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, "
                    + "duracion_segundos, version_juego, es_remake) VALUES (?, 'la2', 420, ?, 1800, '16.24', ?) "
                    + "RETURNING id", Long.class, "ITEMS_G" + numero,
                    Timestamp.from(Instant.parse("2026-12-01T12:00:00Z")), remake);
            jdbc.update("""
                    INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos,
                        muertes, asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones,
                        barones)
                    SELECT ?, (SELECT id FROM perfil WHERE puuid = ? || i), 100 + 100 * (i / 5),
                           CASE WHEN i = 0 THEN 'MIDDLE' ELSE 'TOP' END, CASE WHEN i = 0 THEN ? ELSE 888000 + i END,
                           CASE WHEN i = 0 THEN ? ELSE false END, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0
                      FROM generate_series(0, 9) i""", partida, prefijo, campeon, gano);
            String[] a = arreglos(eventos);
            jdbc.update("INSERT INTO participante_build (participante_id, evento_segundos, evento_items, "
                    + "evento_ventas) SELECT id, CAST(? AS integer[]), CAST(? AS integer[]), CAST(? AS boolean[]) "
                    + "FROM participante WHERE partida_id = ? AND campeon_id = ?", a[0], a[1], a[2], partida, campeon);
        });
        return "ITEMS_G" + numero;
    }

    private JsonNode leer(int campeon, String consulta) throws Exception {
        var respuesta = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/campeones/"
                + campeon + "/estadisticas" + consulta)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.body().toLowerCase()).doesNotContain("puuid").doesNotContain("camp-")
                .doesNotContain("camp_").doesNotContain("oculto").doesNotContain("nombre").doesNotContain("perfil");
        return json.readTree(respuesta.body()).get("items");
    }

    private JsonNode esperado(String texto) {
        return json.readTree(texto);
    }

    private static final String LARGA = "3:1055 4:2003 5:2003 6:3340 60:-2003 500:3006 600:3031 700:3172 800:3003 "
            + "900:3020 1000:3002 1100:3047";

    @Test
    void elContratoCompletoSumaGuardadasYMuestra() throws Exception {
        ddragonBien(0);
        int campeon = 810001;
        guardada(campeon, true, false, LARGA);
        muestreada(campeon, "la2", "MASTER", false, LARGA);
        muestreada(campeon, "la2", "MASTER", true, "3:1036 500:3031 600:3006 700:3003");

        assertThat(leer(campeon, "")).isEqualTo(esperado("""
                {"iniciales":{"partidas":2,"victorias":1,"winrate":50.0,"partidasConDato":3,"items":[1055,2003]},
                 "completosDisponibles":true,
                 "cores":{"partidasConDato":3,"opciones":[
                   {"items":[3006,3031,3003],"partidas":2,"victorias":1,"winrate":50.0},
                   {"items":[3031,3006,3003],"partidas":1,"victorias":1,"winrate":100.0}]},
                 "opciones":[
                   {"posicion":4,"partidasConDato":2,"items":[{"item":3020,"partidas":2,"victorias":1,"winrate":50.0}]},
                   {"posicion":5,"partidasConDato":2,"items":[{"item":3002,"partidas":2,"victorias":1,"winrate":50.0}]},
                   {"posicion":6,"partidasConDato":2,"items":[{"item":3047,"partidas":2,"victorias":1,"winrate":50.0}]}
                 ],
                 "caminos":[
                   {"item":3006,"partidas":3,"partidasConDato":3,"componentes":[]},
                   {"item":3031,"partidas":3,"partidasConDato":3,"componentes":[]},
                   {"item":3003,"partidas":3,"partidasConDato":3,"componentes":[]}
                 ]}"""));
    }

    @Test
    void losCaminosUsanLasDosFuentesUnaVezPorPartidaSinRemakesYConFiltros() throws Exception {
        ddragonBien(0);
        int campeon = 810007;
        String repetida = guardada(campeon, true, false,
                "200:1036 300:1001 310:1042 320:1042 330:1042 335:-1042 400:3006 500:3031 600:3003");
        muestreada(repetida, campeon, "la2", "MASTER", false, "300:1042 400:3006 500:3031 600:3003");
        guardada(campeon, false, true, "300:1042 400:3006 500:3031 600:3003");
        muestreada(campeon, "la1", "MASTER", false, "300:1001 310:1042 320:1042 400:3006");
        muestreada(campeon, "la1", "MASTER", false, "300:1042 400:3006 500:3031 600:3003");

        assertThat(leer(campeon, "").get("caminos").get(0)).isEqualTo(
                esperado("{\"item\":3006,\"partidas\":2,\"partidasConDato\":3,\"componentes\":[1001,1042,1042]}"));
        // Con la región, un empate a una partida sin victorias: gana el de ids menores.
        assertThat(leer(campeon, "?region=la1&tier=MASTER").get("caminos").get(0)).isEqualTo(
                esperado("{\"item\":3006,\"partidas\":1,\"partidasConDato\":2,\"componentes\":[1001,1042,1042]}"));
    }

    @Test
    void losCoresCuentanUnaVezLaPartidaRepetidaComoGuardadaYNoLosRemakes() throws Exception {
        ddragonBien(0);
        int campeon = 810006;
        String repetida = guardada(campeon, true, false, "500:3031 600:3006 700:3003");
        muestreada(repetida, campeon, "la2", "MASTER", false, "500:3006 600:3031 700:3003");
        guardada(campeon, false, true, "500:3003 600:3006 700:3031");

        assertThat(leer(campeon, "").get("cores")).isEqualTo(esperado("""
                {"partidasConDato":1,"opciones":[
                  {"items":[3031,3006,3003],"partidas":1,"victorias":1,"winrate":100.0}]}"""));
    }

    @Test
    void losFiltrosLasPartidasSinBuildYLaCombinacionVacia() throws Exception {
        ddragonBien(0);
        int campeon = 810002;
        muestreada(campeon, "la2", "MASTER", true, "3:1055 500:3031 600:3006 700:3003");
        muestreada(campeon, "la2", "MASTER", true, null);                    // sin eventos
        muestreada(campeon, "la1", "MASTER", false, "3:1036 500:3020 600:3031 700:3003");
        muestreada(campeon, "la2", "CHALLENGER", false, "3:1036 500:3003 600:3020 700:3031");

        JsonNode filtrada = leer(campeon, "?rol=MIDDLE&tier=MASTER&region=la2");
        assertThat(filtrada.get("iniciales").get("partidasConDato").asInt()).isEqualTo(1);
        assertThat(filtrada.get("iniciales").get("items").toString()).isEqualTo("[1055]");
        assertThat(filtrada.get("cores")).isEqualTo(esperado("""
                {"partidasConDato":1,"opciones":[
                  {"items":[3031,3006,3003],"partidas":1,"victorias":1,"winrate":100.0}]}"""));

        assertThat(leer(campeon, "?rol=JUNGLE")).isEqualTo(esperado("""
                {"iniciales":{"partidas":0,"victorias":0,"winrate":null,"partidasConDato":0,"items":null},
                 "completosDisponibles":true,
                 "cores":{"partidasConDato":0,"opciones":[]},
                 "opciones":[{"posicion":4,"partidasConDato":0,"items":[]},
                             {"posicion":5,"partidasConDato":0,"items":[]},
                             {"posicion":6,"partidasConDato":0,"items":[]}],
                 "caminos":[]}"""));
    }

    @Test
    void conPedidosSimultaneosHayUnaSolaDescarga() throws Exception {
        ddragonBien(800);
        List<CompletableFuture<Boolean>> pedidos = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            int campeon = 810100 + i;
            pedidos.add(CompletableFuture.supplyAsync(() -> {
                try {
                    return leer(campeon, "").get("completosDisponibles").asBoolean();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            }));
        }

        assertThat(pedidos).allSatisfy(p -> assertThat(p.get()).isTrue());
        assertThat(descargas()).isEqualTo(1);
    }

    @Test
    void conElCatalogoCaidoResponde200SinCompletosYSeRecuperaPasadaLaEspera(CapturedOutput salida) throws Exception {
        ddragon.stubFor(get(urlEqualTo(VERSIONES)).willReturn(serverError().withBody("detalle-interno")));
        int campeon = 810003;
        muestreada(campeon, "la2", "MASTER", true, "3:1055 500:3031 600:3006 700:3003");

        JsonNode caido = leer(campeon, "");
        assertThat(caido.get("completosDisponibles").asBoolean()).isFalse();
        assertThat(caido.get("cores").isNull()).isTrue();
        assertThat(caido.get("opciones").isNull()).isTrue();
        assertThat(caido.get("caminos").isNull()).isTrue();
        assertThat(caido.get("iniciales").get("items").toString()).isEqualTo("[1055]");
        assertThat(salida.getAll()).contains("catálogo de ítems: host=localhost estado=500 tipo=EstadoHttp")
                .doesNotContain("detalle-interno").doesNotContain(VERSIONES);

        ddragonBien(0);
        assertThat(leer(campeon, "").get("completosDisponibles").asBoolean()).isFalse();     // dentro de la espera
        assertThat(descargas()).isEqualTo(1);

        reloj.avanzar(Duration.ofSeconds(61));
        // La respuesta degradada no quedó en la caché.
        JsonNode recuperado = leer(campeon, "");
        assertThat(recuperado.get("cores").get("partidasConDato").asInt()).isEqualTo(1);
        assertThat(recuperado.get("caminos")).hasSize(3);
        assertThat(descargas()).isEqualTo(2);
    }

    @Test
    void siFallaElRefrescoSigueUsandoLaCopiaAnterior() throws Exception {
        ddragonBien(0);
        muestreada(810004, "la2", "MASTER", true, "500:3031 600:3006 700:3003");
        muestreada(810005, "la2", "MASTER", true, "500:3031 600:3006 700:3003");
        assertThat(leer(810004, "").get("completosDisponibles").asBoolean()).isTrue();

        ddragon.stubFor(get(urlEqualTo(VERSIONES)).willReturn(serverError().withFixedDelay(1_500)));
        reloj.avanzar(Duration.ofHours(25));
        Instant antes = Instant.now();
        assertThat(leer(810005, "").get("cores").get("partidasConDato").asInt()).isEqualTo(1);
        // Con copia vencida no se espera el refresco.
        assertThat(Duration.between(antes, Instant.now())).isLessThan(Duration.ofMillis(1_400));
        Instant limite = Instant.now().plusSeconds(10);
        while (ReflectionTestUtils.getField(catalogo, "enVuelo") != null && Instant.now().isBefore(limite)) {
            Thread.sleep(50);
        }

        assertThat(leer(810005, "?region=la2").get("completosDisponibles").asBoolean()).isTrue();
        assertThat(descargas()).isEqualTo(2);
    }
}
