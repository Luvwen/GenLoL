package com.genlol.api.campeones;

import static com.genlol.api.campeones.PartidasDeMuestra.cronologia;
import static com.genlol.api.campeones.PartidasDeMuestra.descargada;
import static com.genlol.api.campeones.PartidasDeMuestra.detalle;
import static com.genlol.api.campeones.PartidasDeMuestra.puuid;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import javax.sql.DataSource;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.benchmark.Tier;
import com.genlol.api.ingesta.PartidaParaMuestra;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Dormidor;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotClienteProperties;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.AfterEach;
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
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.unit.DataSize;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.json.JsonMapper;

/** La Muestra Apex (KAN-111) contra Postgres real (Testcontainers) y un Riot falso (WireMock). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class MuestraApexIT {

    /** Con catálogo la respuesta queda en la caché; la descarga real se prueba en {@code ItemsIT}. */
    @MockitoBean
    CatalogoItemsService catalogo;

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        registro.add("genlol.apex.roles-campeones.habilitado", () -> "true");
        registro.add("genlol.campeones.muestra.habilitado", () -> "true");
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    DataSource datos;

    @Autowired
    MuestraRepositorio repositorio;

    @Autowired
    CampeonesRepositorio campeones;

    @Autowired
    EstadisticasService estadisticas;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    @AfterEach
    void limpiar() {
        riot.resetAll();
        when(catalogo.actual()).thenReturn(Optional.of(new CatalogoItems(Set.of(), Recetas.NINGUNA)));
        jdbc.update("DELETE FROM muestra_partida");
        jdbc.update("DELETE FROM partida");
        jdbc.update("UPDATE apex_estado SET snapshot_publicado_id = NULL, actualizado_en = NULL, "
                + "refresco_tomado_en = NULL, enriquecimiento_tomado_en = NULL");
        jdbc.update("DELETE FROM apex_snapshot");
        jdbc.update("DELETE FROM apex_jugador");
        jdbc.update("UPDATE apex_resumen_estado SET tomado_en = NULL, turno = 0");
    }

    /** Cliente propio por test: un 429 frena al host y no debe alcanzar a los demás. */
    private MuestraApexService servicio(int maximoPartidas) {
        var props = new RiotClienteProperties(riot.baseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2), 0,
                Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130),
                List.of(new RiotClienteProperties.Limite(1000, Duration.ofSeconds(1))), 50, Duration.ofSeconds(30));
        return new MuestraApexService(repositorio,
                new RiotClient("RGAPI-clave-muestra", props, Clock.systemUTC(), Dormidor.REAL),
                new MuestraProperties(true, maximoPartidas, DataSize.ofGigabytes(5)));
    }

    private static void stubCronologia(String id) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id + "/timeline")).willReturn(okJson(cronologia(id))));
    }

    private static int cronologiasPedidas() {
        return riot.findAll(getRequestedFor(urlPathMatching(".*/timeline"))).size();
    }

    private int contar(String tabla) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabla, Integer.class);
    }

    /** Snapshot Solo/Duo de LAS recién publicado, con esos jugadores en ese tier. */
    private void snapshot(String tier, String... puuids) {
        long id = jdbc.queryForObject("INSERT INTO apex_snapshot (region_codigo, cola_id, creado_en, total_entradas) "
                + "VALUES ('la2', 420, now(), ?) RETURNING id", Long.class, puuids.length);
        for (String puuid : puuids) {
            jdbc.update("INSERT INTO apex_entrada (snapshot_id, puuid, tier_codigo, liga_puntos, victorias, derrotas, "
                    + "veterano, inactivo, nuevo, racha) VALUES (?, ?, ?, 100, 1, 1, false, false, false, false)",
                    id, puuid, tier);
        }
        jdbc.update("UPDATE apex_estado SET snapshot_publicado_id = ?, actualizado_en = now() "
                + "WHERE region_codigo = 'la2' AND cola_id = 420", id);
        // Las demás regiones y colas quedan como recién refrescadas: el Leaderboard no sale a buscarlas.
        jdbc.update("UPDATE apex_estado SET actualizado_en = now() WHERE actualizado_en IS NULL");
    }

    private HttpResponse<String> pedir(String ruta) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static void esperarHasta(BooleanSupplier condicion) throws InterruptedException {
        Instant limite = Instant.now().plusSeconds(20);
        while (!condicion.getAsBoolean()) {
            assertThat(Instant.now()).isBefore(limite);
            Thread.sleep(50);
        }
    }

    /** Ids ranked del jugador y el detalle y la cronología de cada Partida. */
    private static void stubJugador(String puuid, int demora, String... ids) {
        StringBuilder lista = new StringBuilder("[");
        for (String id : ids) {
            lista.append(lista.length() > 1 ? "," : "").append('"').append(id).append('"');
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(
                    detalle(id, 420, 700100, i -> i == 0 ? puuid : puuid(id, i), 10, false))));
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id + "/timeline"))
                    .willReturn(okJson(cronologia(id, i -> i == 0 ? puuid : puuid(id, i)))));
        }
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?type=ranked&count=10"))
                .willReturn(okJson(lista.append(']').toString()).withFixedDelay(demora)));
    }

    @Test
    void elCicloCompletoGuardaElResumenYLaMuestraSinIdentificadoresNiEnLaBaseNiEnLosLogs(CapturedOutput salida)
            throws Exception {
        String apex = "puuid-secreto-AAA";
        snapshot("CHALLENGER", apex, puuid("LA2_11", 3));
        stubJugador(apex, 0, "LA2_11", "LA2_12");
        List<Integer> guardadas = List.of(contar("partida"), contar("perfil"), contar("participante"));

        assertThat(pedir("/leaderboard").statusCode()).isEqualTo(200);
        esperarHasta(() -> contar("muestra_partida") == 2);

        assertThat(contar("apex_resumen")).isEqualTo(1);
        // La muestra va en sus tablas: no crea Partidas, Perfiles ni Participantes.
        assertThat(List.of(contar("partida"), contar("perfil"), contar("participante"))).isEqualTo(guardadas);
        assertThat(contar("muestra_participante")).isEqualTo(20);
        assertThat(cronologiasPedidas()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM muestra_participante WHERE tier_codigo = 'CHALLENGER'",
                Integer.class)).isEqualTo(3);      // el jugador Apex en las dos y otro en una
        assertThat(jdbc.queryForObject("SELECT habilidades[1] || ':' || evento_items[1] || ':' || evento_segundos[1] "
                + "FROM muestra_participante mp JOIN muestra_partida m ON m.id = mp.muestra_partida_id "
                + "WHERE m.riot_id = 'LA2_11' AND mp.campeon_id = 700106", String.class)).isEqualTo("3:1007:7");

        assertThat(jdbc.queryForList("SELECT table_name || '.' || column_name FROM information_schema.columns "
                + "WHERE table_name LIKE 'muestra\\_%' ORDER BY 1", String.class))
                .noneMatch(c -> c.matches("(?i).*(puuid|nombre|etiqueta|participante_id|participant_id|hora|inicio|_en)$"));
        String contenido = jdbc.queryForList("SELECT m::text || mp::text FROM muestra_partida m "
                + "JOIN muestra_participante mp ON mp.muestra_partida_id = m.id", String.class).toString();
        assertThat(contenido).doesNotContain("puuid").doesNotContain("NombreSecreto");
        esperarHasta(() -> salida.getAll().contains("Muestra Apex: región=la2 guardadas=2"));
        assertThat(salida.getAll()).doesNotContain("puuid-secreto").doesNotContain("NombreSecreto")
                .doesNotContain("LA2_1").doesNotContain("RGAPI");

        // Un campeón presente solo en la muestra sale con sus números y queda en la caché.
        var respuesta = json.readTree(pedir("/campeones/700100/estadisticas").body());
        assertThat(respuesta.get("partidas").asInt()).isEqualTo(2);
        assertThat(respuesta.get("partidasMuestra").asInt()).isEqualTo(2);
        jdbc.update("DELETE FROM muestra_partida");
        assertThat(json.readTree(pedir("/campeones/700100/estadisticas").body()).get("partidasMuestra").asInt())
                .isEqualTo(2);
    }

    @Test
    void laRespuestaNoEsperaAUnRiotLentoYHayUnSoloCicloPorMinutoEntreEstadisticasYLeaderboard() throws Exception {
        ReflectionTestUtils.setField(estadisticas, "proximoDisparo", new AtomicReference<>(Instant.MIN));
        snapshot("MASTER", "puuid-secreto-lento", "puuid-secreto-otro");
        stubJugador("puuid-secreto-lento", 1_500, "LA2_21");
        stubJugador("puuid-secreto-otro", 1_500, "LA2_22");

        Instant antes = Instant.now();
        assertThat(pedir("/campeones/700199/estadisticas").statusCode()).isEqualTo(200);
        assertThat(Duration.between(antes, Instant.now())).isLessThan(Duration.ofMillis(1_400));
        assertThat(pedir("/leaderboard").statusCode()).isEqualTo(200);
        assertThat(pedir("/campeones/700198/estadisticas").statusCode()).isEqualTo(200);

        esperarHasta(() -> contar("muestra_partida") == 1);
        assertThat(pedir("/leaderboard").statusCode()).isEqualTo(200);
        Thread.sleep(500);
        assertThat(riot.findAll(getRequestedFor(urlPathMatching("/lol/match/v5/matches/by-puuid/.*")))).hasSize(1);
    }

    @Test
    void unaPartidaCompartidaPorDosJugadoresSeGuardaUnaVezConUnaSolaCronologia() {
        MuestraApexService servicio = servicio(100);
        stubCronologia("LA2_31");

        servicio.recibir(Plataforma.LA2, List.of(descargada("LA2_31", 700200)), true);
        servicio.recibir(Plataforma.LA2, List.of(descargada("LA2_31", 700200)), true);

        assertThat(contar("muestra_partida")).isEqualTo(1);
        assertThat(contar("muestra_participante")).isEqualTo(10);
        assertThat(cronologiasPedidas()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT region_codigo || ' ' || dia || ' ' || parche FROM muestra_partida",
                String.class)).isEqualTo("la2 2025-12-17 16.24");
    }

    private List<String> baneos() {
        return jdbc.queryForList("SELECT riot_id || ' ' || COALESCE(baneos::text, 'sin dato') FROM muestra_partida "
                + "ORDER BY riot_id", String.class);
    }

    @Test
    void guardaLosBaneosDelDetalleQueYaTieneSinPedirNadaMas() {
        String conBaneos = detalle("LA2_32", 700210).replaceFirst("\\]\\}\\}$", "],\"teams\":["
                + "{\"teamId\":100,\"bans\":[{\"championId\":17,\"pickTurn\":1},{\"championId\":-1,\"pickTurn\":2}]},"
                + "{\"teamId\":200,\"bans\":[{\"championId\":11,\"pickTurn\":6},{\"championId\":17,\"pickTurn\":7}]}]}}");
        String sinBaneos = detalle("LA2_33", 700210).replaceFirst("\\]\\}\\}$",
                "],\"teams\":[{\"bans\":[]},{\"bans\":[]}]}}");
        String malos = detalle("LA2_34", 700210).replaceFirst("\\]\\}\\}$",
                "],\"teams\":[{\"bans\":[{\"championId\":\"x\"}]},{\"bans\":[]}]}}");

        servicio(100).recibir(Plataforma.LA2, List.of(descargada("LA2_32", conBaneos), descargada("LA2_33", sinBaneos),
                descargada("LA2_34", malos), descargada("LA2_35", 700210)), false);

        assertThat(baneos()).containsExactly("LA2_32 {11,17}", "LA2_33 {}", "LA2_34 sin dato", "LA2_35 sin dato");
        assertThat(contar("muestra_participante")).isEqualTo(40);
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    private static List<MuestraRepositorio.Fila> filas(int base) {
        List<MuestraRepositorio.Fila> filas = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            filas.add(new MuestraRepositorio.Fila(new PartidaParaMuestra.Participante("p" + i, base + i,
                    PartidasDeMuestra.ROLES.get(i % 5), i < 5, 4, 14, null, null, null, null, null), null, null));
        }
        return filas;
    }

    private <T> List<T> aLaVez(int veces, java.util.function.IntFunction<Callable<T>> tarea) throws Exception {
        var largada = new CountDownLatch(1);
        try (var hilos = Executors.newFixedThreadPool(veces)) {
            var futuros = java.util.stream.IntStream.range(0, veces).mapToObj(i -> hilos.submit(() -> {
                largada.await();
                return tarea.apply(i).call();
            })).toList();
            largada.countDown();
            List<T> resultados = new ArrayList<>();
            for (var futuro : futuros) {
                resultados.add(futuro.get());
            }
            return resultados;
        }
    }

    @Test
    void losGuardadosSimultaneosDeLaMismaPartidaDejanUnaSola() throws Exception {
        var resultados = aLaVez(8, i -> () -> repositorio.guardar("LA2_41", "la2", LocalDate.of(2026, 12, 1), "16.24",
                null, filas(700300), 100));

        assertThat(resultados).containsOnlyOnce(MuestraRepositorio.Guardado.GUARDADA)
                .containsOnly(MuestraRepositorio.Guardado.GUARDADA, MuestraRepositorio.Guardado.REPETIDA);
        assertThat(contar("muestra_participante")).isEqualTo(10);
    }

    @Test
    void elTopeDePartidasSeRespetaConGuardadosSimultaneos() throws Exception {
        var resultados = aLaVez(8, i -> () -> repositorio.guardar("LA2_5" + i, "la2", LocalDate.of(2026, 12, 1), null,
                null, filas(700400), 3));

        assertThat(resultados).filteredOn(r -> r == MuestraRepositorio.Guardado.GUARDADA).hasSize(3);
        assertThat(contar("muestra_partida")).isEqualTo(3);
        assertThat(contar("muestra_participante")).isEqualTo(30);
        assertThat(repositorio.hayLugar(3, Long.MAX_VALUE)).isFalse();
        assertThat(repositorio.hayLugar(4, Long.MAX_VALUE)).isTrue();
        assertThat(repositorio.hayLugar(4, 1)).isFalse();      // tope de tamaño de la base
    }

    @Test
    void conElLockTomadoPorOtroElGuardadoFallaALosCincoSegundosSinGuardar(CapturedOutput salida) throws Exception {
        try (Connection bloqueo = datos.getConnection()) {
            bloqueo.setAutoCommit(false);
            try (var sentencia = bloqueo.createStatement()) {
                sentencia.execute("SELECT pg_advisory_xact_lock(" + MuestraRepositorio.BLOQUEO_MUESTRA + ")");
                Instant antes = Instant.now();
                CompletableFuture.runAsync(() -> servicio(100).recibir(Plataforma.LA2,
                        List.of(descargada("LA2_63", 700550)), false)).get(15, TimeUnit.SECONDS);
                assertThat(Duration.between(antes, Instant.now())).isGreaterThan(Duration.ofMillis(4_500));
            } finally {
                bloqueo.rollback();
            }
        }
        assertThat(contar("muestra_partida")).isZero();
        assertThat(salida.getAll()).contains("guardadas=0", "fallas=1").doesNotContain("LA2_63")
                .doesNotContain("lock timeout");
    }

    @Test
    void unaPartidaEntraCompletaONoEntra(CapturedOutput salida) {
        List<MuestraRepositorio.Fila> malas = filas(700500);
        malas.set(9, malas.get(0));      // campeón repetido: falla el último insert

        assertThatThrownBy(() -> repositorio.guardar("LA2_61", "la2", LocalDate.of(2026, 12, 1), null, null, malas,
                100))
                .isInstanceOf(DataAccessException.class);
        assertThat(contar("muestra_partida")).isZero();
        assertThat(contar("muestra_participante")).isZero();

        String repetido = detalle("LA2_62", 700500).replace("\"championId\":700509", "\"championId\":700500");
        servicio(100).recibir(Plataforma.LA2, List.of(descargada("LA2_62", repetido)), false);
        assertThat(contar("muestra_partida")).isZero();
        assertThat(salida.getAll()).contains("fallas=1").doesNotContain("LA2_62").doesNotContain("duplicate key")
                .doesNotContain("puuid-secreto");
    }

    @Test
    void un429DeRiotCortaLasCronologiasYGuardaLasPartidasSinBuild() {
        riot.stubFor(get(urlPathMatching(".*/timeline"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "30")));

        servicio(100).recibir(Plataforma.LA2,
                List.of(descargada("LA2_71", 700600), descargada("LA2_72", 700600), descargada("LA2_73", 700600)), true);

        assertThat(cronologiasPedidas()).isEqualTo(1);
        assertThat(contar("muestra_partida")).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM muestra_participante WHERE habilidades IS NULL "
                + "AND evento_items IS NULL AND evento_segundos IS NULL AND runas_principales IS NOT NULL",
                Integer.class)).isEqualTo(30);
    }

    /** Una Partida guardada por la ingesta: MIDDLE usa {@code campeon}, con ese tier si no es nulo. */
    private void guardada(String riotId, String region, int campeon, boolean gano, String tier) {
        tx.executeWithoutResult(estado -> {
            long partida = jdbc.queryForObject("INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, "
                    + "duracion_segundos, version_juego) VALUES (?, ?, 420, ?, 1800, '16.24') RETURNING id", Long.class,
                    riotId, region, Timestamp.from(Instant.parse("2026-12-01T12:00:00Z")));
            for (int i = 0; i < 10; i++) {
                jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES (?, 'la2', 'n', 't') "
                        + "ON CONFLICT (puuid) DO NOTHING", "muestra-" + riotId + i);
                long perfil = jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = ?", Long.class,
                        "muestra-" + riotId + i);
                jdbc.update("INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos, "
                        + "muertes, asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, "
                        + "dragones, barones) VALUES (?, ?, 100, 'MIDDLE', ?, ?, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0)",
                        partida, perfil, i == 0 ? campeon : 888000 + i, gano);
                if (i == 0 && tier != null) {
                    jdbc.update("INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, "
                            + "derrotas) VALUES (?, 420, ?, 'I', 0, 0, 0)", perfil, tier);
                }
            }
        });
    }

    private void muestreada(String riotId, String region, int campeon, String rol, boolean gano, String tier) {
        repositorio.guardar(riotId, region, LocalDate.of(2026, 12, 1), "16.24", null, List.of(new MuestraRepositorio.Fila(
                new PartidaParaMuestra.Participante("x", campeon, rol, gano, null, null, null, null, null, null, null),
                tier, null)), 1_000);
    }

    @Test
    void unaPartidaEnLasDosFuentesCuentaUnaVezYMandaLaGuardada() {
        // Importada antes de muestrearla.
        guardada("LA2_81", "la2", 700700, true, null);
        muestreada("LA2_81", "la2", 700700, "MIDDLE", false, null);
        assertThat(campeones.porRol(700700, null, null)).isEqualTo(Map.of(Rol.MIDDLE, new Conteo(1, 1, 0)));

        // Importada después.
        muestreada("LA2_82", "la2", 700701, "MIDDLE", false, "MASTER");
        assertThat(campeones.porRol(700701, null, null)).isEqualTo(Map.of(Rol.MIDDLE, new Conteo(1, 0, 1)));
        guardada("LA2_82", "la2", 700701, true, null);
        assertThat(campeones.porRol(700701, null, null)).isEqualTo(Map.of(Rol.MIDDLE, new Conteo(1, 1, 0)));
        // La de la muestra no vuelve a entrar porque la guardada quede fuera del filtro.
        assertThat(campeones.porRol(700701, Tier.MASTER, null)).isEmpty();
    }

    private static final List<Integer> Q_W = List.of(1, 2, 3, 1, 1, 4, 1, 2, 1, 2, 4, 2, 2, 3, 3, 4, 3, 3);

    private static PartidaParaMuestra.Participante conBuild(int campeon, boolean gano, int hechizo1, int hechizo2) {
        return new PartidaParaMuestra.Participante("x", campeon, "MIDDLE", gano, hechizo1, hechizo2, 8000, 8400,
                List.of(8005, 9111, 9104, 8014), List.of(8473, 8242), List.of(5008, 5010, 5001));
    }

    private void muestreadaConBuild(String riotId, int campeon, boolean gano, int hechizo1, int hechizo2) {
        repositorio.guardar(riotId, "la2", LocalDate.of(2026, 12, 1), "16.24", null, List.of(new MuestraRepositorio.Fila(
                conBuild(campeon, gano, hechizo1, hechizo2), null,
                new PartidaParaMuestra.Build(Q_W, List.of()))), 1_000);
    }

    @Test
    void losBloquesSumanLasDosFuentesYUnaPartidaRepetidaCuentaUnaVez() throws Exception {
        int campeon = 700710;
        guardada("LA2_83", "la2", campeon, true, null);      // guardada sin build: aporta solo hechizos
        jdbc.update("UPDATE participante SET hechizo1 = 4, hechizo2 = 14 WHERE campeon_id = ?", campeon);
        muestreadaConBuild("LA2_83", campeon, false, 4, 7);  // la misma Partida: no cuenta
        muestreadaConBuild("LA2_84", campeon, false, 14, 4);
        muestreadaConBuild("LA2_85", campeon, true, 4, 14);

        var respuesta = json.readTree(pedir("/campeones/" + campeon + "/estadisticas").body());

        assertThat(respuesta.get("partidas").asInt()).isEqualTo(3);
        assertThat(respuesta.get("hechizos").get("partidasConDato").asInt()).isEqualTo(3);
        assertThat(respuesta.get("hechizos").get("partidas").asInt()).isEqualTo(3);
        assertThat(respuesta.get("hechizos").get("victorias").asInt()).isEqualTo(2);
        for (String bloque : List.of("runas", "habilidades")) {
            assertThat(respuesta.get(bloque).get("partidasConDato").asInt()).as(bloque).isEqualTo(2);
            assertThat(respuesta.get(bloque).get("partidas").asInt()).as(bloque).isEqualTo(2);
            assertThat(respuesta.get(bloque).get("victorias").asInt()).as(bloque).isEqualTo(1);
        }
    }

    @Test
    void lasFilasLleganPorTandasYVenLaMismaFotoQueElConteo() {
        int campeon = 700720;
        jdbc.update("INSERT INTO muestra_partida (riot_id, region_codigo, dia) "
                + "SELECT 'LA2_T' || n, 'la2', DATE '2026-12-01' FROM generate_series(1, 1200) n");
        jdbc.update("INSERT INTO muestra_participante (muestra_partida_id, campeon_id, rol, gano) "
                + "SELECT id, ?, 'MIDDLE', true FROM muestra_partida", campeon);
        List<Integer> cursores = new ArrayList<>();
        AtomicInteger filas = new AtomicInteger();

        campeones.enLaMismaFoto(() -> {
            assertThat(campeones.porRol(campeon, null, null).get(Rol.MIDDLE).partidas()).isEqualTo(1200);
            // Otra conexión guarda una Partida entre las dos lecturas.
            CompletableFuture.runAsync(() -> repositorio.guardar("LA2_86", "la2", LocalDate.of(2026, 12, 1), null,
                    null, List.of(new MuestraRepositorio.Fila(conBuild(campeon, true, 4, 14), null, null)), 10_000)).join();
            campeones.filas(campeon, Rol.MIDDLE, null, null, fila -> {
                if (filas.getAndIncrement() == 0) {
                    // Por parámetro: con el texto en la consulta, se contaría a sí misma.
                    cursores.add(jdbc.queryForObject("SELECT count(*) FROM pg_cursors WHERE statement LIKE ?",
                            Integer.class, "%participante_build%"));
                }
            });
            return null;
        });

        assertThat(filas).hasValue(1200);
        // Hay un cursor abierto en la misma conexión: no se trajo todo de una vez.
        assertThat(cursores).containsExactly(1);
        assertThat(campeones.porRol(campeon, null, null).get(Rol.MIDDLE).partidas()).isEqualTo(1201);
    }

    @Test
    void unViajeLentoDelCursorTambienSeCorta() {
        JdbcTemplate porTandas = new JdbcTemplate(datos);
        porTandas.setFetchSize(500);
        AtomicInteger filas = new AtomicInteger();
        long inicio = System.nanoTime();

        // La primera tanda llega bien y la base se traba en la segunda.
        assertThatThrownBy(() -> campeones.enLaMismaFoto(() -> {
            porTandas.query("SELECT CASE WHEN n = 700 THEN pg_sleep(8)::text END FROM generate_series(1, 1200) n",
                    rs -> {
                        filas.incrementAndGet();
                    });
            return null;
        })).isInstanceOf(DataAccessException.class);

        assertThat(filas).hasValue(500);
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(6));
        // El tope es de esa transacción: no queda puesto en la conexión del pool.
        assertThat(jdbc.queryForObject("SHOW statement_timeout", String.class)).isEqualTo("0");
    }

    @Test
    void laLecturaDeFilasTieneUnTopeTotalDeDosSegundos() {
        muestreada("LA2_87", "la2", 700730, "MIDDLE", true, null);
        muestreada("LA2_88", "la2", 700730, "MIDDLE", true, null);

        assertThatThrownBy(() -> campeones.enLaMismaFoto(() -> {
            campeones.filas(700730, Rol.MIDDLE, null, null, fila -> {
                try {
                    Thread.sleep(2_100);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            });
            return null;
        })).isInstanceOf(QueryTimeoutException.class);
    }

    @Test
    void losFiltrosSeAplicanSobreLasDosFuentes() {
        guardada("LA2_91", "la2", 700800, true, "MASTER");
        guardada("LA1_92", "la1", 700800, false, null);
        muestreada("LA2_93", "la2", 700800, "MIDDLE", false, "MASTER");
        muestreada("LA2_94", "la2", 700800, "TOP", true, "CHALLENGER");
        muestreada("LA1_95", "la1", 700800, "MIDDLE", true, null);
        muestreada("LA2_96", "la2", 700800, null, true, "MASTER");

        assertThat(campeones.porRol(700800, null, null))
                .isEqualTo(Map.of(Rol.MIDDLE, new Conteo(4, 2, 2), Rol.TOP, new Conteo(1, 1, 1)));
        assertThat(campeones.porRol(700800, null, Plataforma.LA1))
                .isEqualTo(Map.of(Rol.MIDDLE, new Conteo(2, 1, 1)));
        assertThat(campeones.porRol(700800, Tier.MASTER, null))
                .isEqualTo(Map.of(Rol.MIDDLE, new Conteo(2, 1, 1)));
        assertThat(campeones.porRol(700800, Tier.CHALLENGER, Plataforma.LA2))
                .isEqualTo(Map.of(Rol.TOP, new Conteo(1, 1, 1)));
        assertThat(campeones.porRol(700800, Tier.IRON, null)).isEmpty();
    }

    @Test
    void laLecturaSeCortaALosDosSegundos() throws Exception {
        try (Connection bloqueo = datos.getConnection()) {
            bloqueo.setAutoCommit(false);
            try (var sentencia = bloqueo.createStatement()) {
                sentencia.execute("LOCK TABLE muestra_participante IN ACCESS EXCLUSIVE MODE");
                Instant antes = Instant.now();
                assertThatThrownBy(() -> campeones.porRol(700900, null, null)).isInstanceOf(DataAccessException.class);
                assertThat(Duration.between(antes, Instant.now()))
                        .isBetween(Duration.ofMillis(1_800), Duration.ofSeconds(5));
            } finally {
                bloqueo.rollback();
            }
        }
    }
}
