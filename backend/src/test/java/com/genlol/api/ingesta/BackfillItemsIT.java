package com.genlol.api.ingesta;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Backfill de ítems, runas y hechizos (KAN-60) de punta a punta: Partidas guardadas como antes de
 * KAN-45 (sin equipamiento) en Postgres real, y Match-V5 simulado con WireMock.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class BackfillItemsIT {

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void riotFalso(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.backoff-inicial", () -> "1ms");
        registro.add("genlol.riot.cliente.backoff-maximo", () -> "5ms");
        registro.add("genlol.riot.cliente.max-reintentos", () -> "1");
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        registro.add("genlol.riot.cliente.fallas-para-abrir-circuito", () -> "1000");
        registro.add("genlol.backfill-items.presupuesto-por-minuto", () -> "1000");
        registro.add("genlol.backfill-items.lote", () -> "2");
    }

    @Autowired
    BackfillItemsService backfill;

    @Autowired
    BackfillItemsRepositorio backfillRepositorio;

    @Autowired
    IngestaRepositorio ingesta;

    @Autowired
    ImportacionService importacion;

    @Autowired
    PlatformTransactionManager transacciones;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationContext contexto;

    private static final BackfillItemsService.Opciones TODAS = new BackfillItemsService.Opciones(false, null);

    /**
     * La base es compartida con otros tests: una pasada previa revisa sus Partidas sin ítems (Riot
     * falso responde 404 a lo que no se simuló) para que cada test vea solo las suyas.
     */
    @BeforeEach
    void limpiarPendientesAjenas() {
        backfill.correr(TODAS);
        riot.resetAll();
    }

    // --- helpers -----------------------------------------------------------

    /** Guarda Partidas como antes de KAN-45 (sin ítems, runas ni hechizos) y simula su detalle completo. */
    private List<String> viejas(String prefijo, int cantidad) {
        List<String> ids = IntStream.range(0, cantidad).mapToObj(i -> String.format("LA2_%s%03d", prefijo, i)).toList();
        for (String id : ids) {
            String puuid = "puuid-" + id.toLowerCase();
            PartidaImportada vieja = MapeoPartida.mapear(id, Plataforma.LA2,
                    PartidasDePrueba.leer(PartidasDePrueba.json(id, puuid, 420, 10))).orElseThrow();
            new TransactionTemplate(transacciones).execute(s -> ingesta.guardarPartida(vieja));
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id))
                    .willReturn(okJson(PartidasDePrueba.jsonCompleto(id, puuid, null, null))));
        }
        return ids;
    }

    private int filas(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int items(String id) {
        return filas("""
                SELECT count(*) FROM participante_item i JOIN participante x ON x.id = i.participante_id
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = ?""", id);
    }

    private int completos(String id) {
        return filas("""
                SELECT count(*) FROM participante x JOIN partida p ON p.id = x.partida_id
                 WHERE p.riot_id = ? AND x.hechizo1 = 4 AND x.hechizo2 = 14 AND x.runa_principal = 8005
                   AND x.estilo_secundario = 8100 AND x.nivel_campeon = 16""", id);
    }

    private int pedidosA(String id) {
        return riot.findAll(getRequestedFor(urlEqualTo("/lol/match/v5/matches/" + id))).size();
    }

    // --- tests -------------------------------------------------------------

    @Test
    void unaPartidaViejaQuedaConSusItemsRunasYHechizos() {
        String id = viejas("601", 1).getFirst();
        assertThat(items(id)).isZero();

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r.completadas()).isEqualTo(1);
        assertThat(r.restantes()).isZero();
        // 4 slots ocupados por jugador (0, 1, 3 y la baratija), como una Partida nueva.
        assertThat(items(id)).isEqualTo(40);
        assertThat(completos(id)).isEqualTo(10);
        assertThat(filas("SELECT count(*) FROM partida WHERE riot_id = ? AND items_revisados_en IS NOT NULL", id))
                .isEqualTo(1);
    }

    @Test
    void esIdempotenteLaSegundaCorridaNoCambiaNadaNiLlamaARiot() {
        List<String> ids = viejas("602", 3);
        backfill.correr(TODAS);
        String antes = jdbc.queryForObject("""
                SELECT string_agg(i.participante_id || ':' || i.slot || ':' || i.item_id, ',' ORDER BY i.participante_id, i.slot)
                  FROM participante_item i""", String.class);
        riot.resetRequests();

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r.pendientes()).isZero();
        assertThat(r.completadas()).isZero();
        assertThat(riot.findAll(getRequestedFor(urlPathMatching("/lol/match/v5/matches/.*")))).isEmpty();
        assertThat(jdbc.queryForObject("""
                SELECT string_agg(i.participante_id || ':' || i.slot || ':' || i.item_id, ',' ORDER BY i.participante_id, i.slot)
                  FROM participante_item i""", String.class)).isEqualTo(antes);
        ids.forEach(id -> assertThat(items(id)).isEqualTo(40));
    }

    @Test
    void noBorraNiPisaDatosExistentes() {
        String id = viejas("603", 1).getFirst();
        // Un Participante ya tenía un hechizo distinto del de Riot.
        long participante = jdbc.queryForObject("""
                SELECT x.id FROM participante x JOIN partida p ON p.id = x.partida_id JOIN perfil f ON f.id = x.perfil_id
                 WHERE p.riot_id = ? AND f.puuid = ?""", Long.class, id, "puuid-" + id.toLowerCase());
        jdbc.update("UPDATE participante SET hechizo1 = 7 WHERE id = ?", participante);
        int participantes = filas("SELECT count(*) FROM participante x JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = ?", id);
        int perfiles = filas("SELECT count(*) FROM perfil");

        backfill.correr(TODAS);

        assertThat(filas("SELECT hechizo1 FROM participante WHERE id = ?", participante)).isEqualTo(7);
        assertThat(filas("SELECT count(*) FROM participante x JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = ?", id))
                .isEqualTo(participantes);
        assertThat(filas("SELECT count(*) FROM perfil")).isEqualTo(perfiles);

        // Completar de nuevo no pisa un slot que ya tiene ítem.
        jdbc.update("UPDATE participante_item SET item_id = 1001 WHERE participante_id = ? AND slot = 0", participante);
        PartidaImportada completa = MapeoPartida.mapear(id, Plataforma.LA2, PartidasDePrueba.leer(
                PartidasDePrueba.jsonCompleto(id, "puuid-" + id.toLowerCase(), null, null))).orElseThrow();
        long partidaId = filas("SELECT id FROM partida WHERE riot_id = ?", id);
        new TransactionTemplate(transacciones).executeWithoutResult(s -> backfillRepositorio.completar(partidaId, completa));
        assertThat(filas("SELECT item_id FROM participante_item WHERE participante_id = ? AND slot = 0", participante))
                .isEqualTo(1001);
        assertThat(items(id)).isEqualTo(40);
    }

    @Test
    void esReanudableTrasUnCorteSigueSinRepetir() {
        List<String> ids = viejas("604", 3);

        BackfillItemsService.Resultado primera = backfill.correr(new BackfillItemsService.Opciones(false, 1)).orElseThrow();
        assertThat(primera.completadas()).isEqualTo(1);
        assertThat(primera.restantes()).isEqualTo(2);

        BackfillItemsService.Resultado segunda = backfill.correr(TODAS).orElseThrow();

        assertThat(segunda.completadas()).isEqualTo(2);
        ids.forEach(id -> {
            assertThat(items(id)).isEqualTo(40);
            assertThat(pedidosA(id)).isEqualTo(1);
        });
    }

    @Test
    void unFalloDeRiotEnUnaPartidaNoRevierteLasYaCompletas() {
        List<String> ids = viejas("605", 3);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(1))).willReturn(aResponse().withStatus(400)));

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r.completadas()).isEqualTo(2);
        assertThat(r.errores()).isEqualTo(1);
        assertThat(r.restantes()).isEqualTo(1);
        assertThat(items(ids.get(0))).isEqualTo(40);
        assertThat(items(ids.get(1))).isZero();
        assertThat(items(ids.get(2))).isEqualTo(40);
    }

    @Test
    void unaPartidaQueRiotYaNoTieneSeOmiteYQuedaContada() {
        List<String> ids = viejas("606", 2);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(0))).willReturn(aResponse().withStatus(404)));

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();
        riot.resetRequests();

        assertThat(r.omitidas()).isEqualTo(1);
        assertThat(r.completadas()).isEqualTo(1);
        assertThat(r.restantes()).isZero();
        // Omitida = revisada: no vuelve a pedirse (sin bucle).
        assertThat(backfill.correr(TODAS).orElseThrow().pendientes()).isZero();
        assertThat(pedidosA(ids.get(0))).isZero();
    }

    @Test
    void conRiotCaidoSeDetieneSinMarcarNada() {
        List<String> ids = viejas("607", 2);
        ids.forEach(id -> riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(aResponse().withStatus(503))));

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r.detenido()).isTrue();
        assertThat(r.restantes()).isEqualTo(2);
        assertThat(pedidosA(ids.get(1))).isZero();
    }

    @Test
    void laSimulacionSoloCuentaSinEscribirNiLlamarARiot() {
        String id = viejas("608", 1).getFirst();

        BackfillItemsService.Resultado r = backfill.correr(new BackfillItemsService.Opciones(true, null)).orElseThrow();

        assertThat(r.pendientes()).isEqualTo(1);
        assertThat(items(id)).isZero();
        assertThat(pedidosA(id)).isZero();
        assertThat(filas("SELECT count(*) FROM partida WHERE riot_id = ? AND items_revisados_en IS NULL", id)).isEqualTo(1);
    }

    @Test
    void dosCorridasALaVezNoSePisanLaSegundaNoArranca() {
        try (var bloqueo = backfillRepositorio.bloquear().orElseThrow()) {
            assertThat(backfill.correr(TODAS)).isEmpty();
        }
        assertThat(backfill.correr(TODAS)).isPresent();
    }

    @Test
    void siNingunPuuidDeRiotCoincideLaPartidaNoSeMarcaYSigueEnLaMetrica() {
        String id = viejas("612", 1).getFirst();
        // Riot responde con otros PUUID (p. ej. cifrados con otra key): no hay a quién completar.
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id))
                .willReturn(okJson(PartidasDePrueba.jsonCompleto(id, "puuid-otra-key", null, null).replace("la2-612", "otra-612"))));
        long metrica = backfillRepositorio.contarSinItems();

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r.completadas()).isZero();
        assertThat(r.errores()).isEqualTo(1);
        assertThat(items(id)).isZero();
        assertThat(filas("SELECT count(*) FROM partida WHERE riot_id = ? AND items_revisados_en IS NULL", id)).isEqualTo(1);
        assertThat(backfillRepositorio.contarSinItems()).isEqualTo(metrica);
    }

    @Test
    void laIngestaGuardaElEquipamientoDeTodaPartidaImportadaYLaMetricaNoLaCuenta() {
        long antes = backfillRepositorio.contarSinItems();
        // Por el flujo real de importación (ImportacionService), con Match-V5 simulado.
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Nueva/LAS"))
                .willReturn(okJson("{\"puuid\":\"puuid-nueva-609\",\"gameName\":\"Nueva\",\"tagLine\":\"LAS\"}")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/puuid-nueva-609/ids?start=0&count=20"))
                .willReturn(okJson("[\"LA2_609000\"]")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_609000"))
                .willReturn(okJson(PartidasDePrueba.jsonCompleto("LA2_609000", "puuid-nueva-609", null, PartidasDePrueba.EQUIPOS))));
        importacion.importarPrimeraVez(RiotId.parsear("Nueva#LAS"), Plataforma.LA2);

        assertThat(items("LA2_609000")).isEqualTo(40);
        assertThat(completos("LA2_609000")).isEqualTo(10);
        assertThat(backfillRepositorio.contarSinItems()).isEqualTo(antes);
        assertThat(backfillRepositorio.contarPendientes()).isZero();

        // Una vieja sí cuenta en la métrica, hasta que el backfill la completa.
        viejas("610", 1);
        assertThat(backfillRepositorio.contarSinItems()).isEqualTo(antes + 1);
        backfill.correr(TODAS);
        assertThat(backfillRepositorio.contarSinItems()).isEqualTo(antes);
    }

    @Test
    void losLogsNoTraenPuuidNiRiotIdYNoHayRutaNiComandoSinElPerfil(CapturedOutput salida) {
        List<String> ids = viejas("611", 2);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(0))).willReturn(aResponse().withStatus(404)));

        backfill.correr(TODAS);

        String logs = salida.getAll();
        assertThat(logs).contains("Backfill de ítems");
        assertThat(logs).doesNotContain("puuid-la2_611").doesNotContain("LA2_611").doesNotContain("test-key");
        // El comando existe solo con el perfil "backfill".
        assertThat(contexto.getBeanNamesForType(BackfillItemsComando.class)).isEmpty();
    }
}
