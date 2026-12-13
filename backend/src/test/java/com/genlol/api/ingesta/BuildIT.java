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
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Build de cada Participante (KAN-69): importación y backfill contra Postgres real y Match-V5 simulado. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class BuildIT {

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
        registro.add("genlol.backfill-build.presupuesto-por-minuto", () -> "1000");
        registro.add("genlol.backfill-build.lote", () -> "2");
    }

    @Autowired
    ImportacionService importacion;

    @Autowired
    BackfillBuildService backfill;

    @Autowired
    BackfillItemsRepositorio bloqueos;

    @Autowired
    IngestaRepositorio ingesta;

    @Autowired
    PlatformTransactionManager transacciones;

    @Autowired
    JdbcTemplate jdbc;

    private static final BackfillItemsService.Opciones TODAS = new BackfillItemsService.Opciones(false, null);

    /** La base es compartida con otros tests: sus Partidas quedan revisadas para ver solo las propias. */
    @BeforeEach
    void revisarLasAjenas() {
        jdbc.update("UPDATE partida SET build_revisada_en = now() WHERE build_revisada_en IS NULL");
        riot.resetAll();
    }

    // --- helpers -----------------------------------------------------------

    private static String puuid(String id) {
        return "puuid-" + id.toLowerCase();
    }

    private void detalle(String id) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id))
                .willReturn(okJson(PartidasDePrueba.jsonCompleto(id, puuid(id), null, null))));
    }

    private void cronologia(String id, ResponseDefinitionBuilder respuesta) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id + "/timeline")).willReturn(respuesta));
    }

    private static ResponseDefinitionBuilder conEventos(String id) {
        return okJson(PartidasDePrueba.cronologia(id, puuid(id), PartidasDePrueba.EVENTOS));
    }

    /** Importa por el flujo real un Perfil con esas Partidas. */
    private int importar(String nombre, List<String> ids) {
        String puuid = "puuid-" + nombre.toLowerCase();
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson(ids.stream().collect(Collectors.joining("\",\"", "[\"", "\"]")))));
        ids.forEach(this::detalle);
        return importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2).partidasNuevas();
    }

    /** Partidas guardadas como antes de KAN-69: sin build ni marca, con su detalle y cronología en Riot. */
    private List<String> viejas(String prefijo, int cantidad) {
        List<String> ids = IntStream.range(0, cantidad).mapToObj(i -> String.format("LA2_%s%03d", prefijo, i)).toList();
        for (String id : ids) {
            PartidaImportada vieja = MapeoPartida.mapear(id, Plataforma.LA2,
                    PartidasDePrueba.leer(PartidasDePrueba.json(id, puuid(id), 420, 10))).orElseThrow();
            new TransactionTemplate(transacciones).execute(s -> ingesta.guardarPartida(vieja));
            detalle(id);
            cronologia(id, conEventos(id));
        }
        return ids;
    }

    private Map<String, Object> build(String id, String puuid) {
        return jdbc.queryForMap("""
                SELECT b.estilo_principal, b.runas_principales::text AS principales, b.runas_secundarias::text AS secundarias,
                       b.fragmentos::text AS fragmentos, b.habilidades::text AS habilidades,
                       b.evento_segundos::text AS segundos, b.evento_items::text AS items, b.evento_ventas::text AS ventas
                  FROM participante_build b JOIN participante x ON x.id = b.participante_id
                  JOIN partida p ON p.id = x.partida_id JOIN perfil f ON f.id = x.perfil_id
                 WHERE p.riot_id = ? AND f.puuid = ?""", id, puuid);
    }

    private int filas(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int conBuild(String id) {
        return filas("""
                SELECT count(*) FROM participante_build b JOIN participante x ON x.id = b.participante_id
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = ?""", id);
    }

    private int conOrden(String id) {
        return filas("""
                SELECT count(*) FROM participante_build b JOIN participante x ON x.id = b.participante_id
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = ? AND b.evento_items IS NOT NULL""", id);
    }

    private boolean revisada(String id) {
        return filas("SELECT count(*) FROM partida WHERE riot_id = ? AND build_revisada_en IS NOT NULL", id) == 1;
    }

    private void verificarCompleta(String id) {
        assertThat(build(id, puuid(id))).isEqualTo(Map.of("estilo_principal", 8000, "principales", "{8005,9111}",
                "secundarias", "{8139}", "fragmentos", "{5005,5008,5001}", "habilidades", "{1,2}",
                "segundos", "{5,6,600}", "items", "{1055,2003,2003}", "ventas", "{f,f,t}"));
        assertThat(conOrden(id)).isEqualTo(10);
        assertThat(revisada(id)).isTrue();
    }

    private int cronologiasPedidas() {
        return riot.findAll(getRequestedFor(urlPathMatching(".*/timeline"))).size();
    }

    // --- importación -------------------------------------------------------

    @Test
    void importarUnaPartidaGuardaLaBuildDeLosDiez() {
        cronologia("LA2_690001", conEventos("LA2_690001"));

        assertThat(importar("Build", List.of("LA2_690001"))).isEqualTo(1);

        verificarCompleta("LA2_690001");
        // Quien compró y deshizo queda sin compras: vacío, no nulo.
        assertThat(build("LA2_690001", "la2-690001-j1")).containsEntry("items", "{}").containsEntry("habilidades", "{}");
        assertThat(cronologiasPedidas()).isEqualTo(1);
    }

    @Test
    void sinCronologiaOConUnaInvalidaLaPartidaSeGuardaConSusRunasYQuedaPendiente(CapturedOutput salida) {
        cronologia("LA2_690011", aResponse().withStatus(404));
        cronologia("LA2_690012", okJson("{\"metadata\":{\"matchId\":\"OTRA_1\"}}"));
        cronologia("LA2_690013", conEventos("LA2_690013"));
        List<String> ids = List.of("LA2_690011", "LA2_690012", "LA2_690013");

        assertThat(importar("Parcial", ids)).isEqualTo(3);

        for (String id : ids.subList(0, 2)) {
            assertThat(conBuild(id)).isEqualTo(10);
            assertThat(conOrden(id)).isZero();
            assertThat(revisada(id)).isFalse();
        }
        verificarCompleta("LA2_690013");
        assertThat(salida.getAll()).doesNotContain("puuid-la2_69001");
    }

    @Test
    void siRiotFallaConUnaCronologiaNoSePidenMasYLasPartidasSeGuardanIgual() {
        List<String> ids = List.of("LA2_690021", "LA2_690022", "LA2_690023");
        ids.forEach(id -> cronologia(id, aResponse().withStatus(503)));

        assertThat(importar("Caida", ids)).isEqualTo(3);

        // Un pedido y su reintento, solo de la primera.
        riot.verify(2, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_690021/timeline")));
        assertThat(cronologiasPedidas()).isEqualTo(2);
        ids.forEach(id -> assertThat(revisada(id)).isFalse());
        assertThat(filas("SELECT count(*) FROM evaluacion e JOIN participante x ON x.id = e.participante_id "
                + "JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = 'LA2_690023'")).isPositive();
    }

    @Test
    void borrarUnaPartidaBorraLaBuildDeSusParticipantes() {
        cronologia("LA2_690031", conEventos("LA2_690031"));
        importar("Borrada", List.of("LA2_690031"));
        int antes = filas("SELECT count(*) FROM participante_build");

        // Base de Testcontainers, descartable: la retención borra Partidas enteras.
        jdbc.update("DELETE FROM partida WHERE riot_id = 'LA2_690031'");

        assertThat(filas("SELECT count(*) FROM participante_build")).isEqualTo(antes - 10);
    }

    // --- backfill ----------------------------------------------------------

    @Test
    void elBackfillCompletaLasPartidasViejasYUnaSegundaCorridaNoLlamaARiot() {
        List<String> ids = viejas("6911", 3);
        assertThat(conBuild(ids.getFirst())).isZero();

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r).isEqualTo(new BackfillItemsService.Resultado(3, 3, 0, 0, 0, false));
        ids.forEach(this::verificarCompleta);
        riot.resetRequests();
        assertThat(backfill.correr(TODAS).orElseThrow().pendientes()).isZero();
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    @Test
    void elBackfillCompletaElOrdenDeLasQueSeImportaronSinElYNoPisaLoQueHay() {
        String id = "LA2_691201";
        cronologia(id, aResponse().withStatus(503));
        importar("Tarde", List.of(id));
        jdbc.update("""
                UPDATE participante_build b SET runas_principales = '{9999}' FROM participante x, partida p
                 WHERE x.id = b.participante_id AND p.id = x.partida_id AND p.riot_id = ?""", id);
        cronologia(id, conEventos(id));

        assertThat(backfill.correr(TODAS).orElseThrow().completadas()).isEqualTo(1);

        assertThat(build(id, puuid(id))).containsEntry("principales", "{9999}").containsEntry("items", "{1055,2003,2003}");
    }

    @Test
    void elBackfillOmiteLasQueRiotYaNoTieneYGuardaLasRunasSiSoloFaltaLaCronologia() {
        List<String> ids = viejas("6913", 3);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(0))).willReturn(aResponse().withStatus(404)));
        cronologia(ids.get(1), aResponse().withStatus(404));

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r).isEqualTo(new BackfillItemsService.Resultado(3, 1, 2, 0, 0, false));
        assertThat(conBuild(ids.get(0))).isZero();
        assertThat(conBuild(ids.get(1))).isEqualTo(10);
        assertThat(conOrden(ids.get(1))).isZero();
        verificarCompleta(ids.get(2));
    }

    @Test
    void conRiotCaidoElBackfillSeDetieneYAlReanudarSigueDondeQuedo() {
        List<String> ids = viejas("6914", 5);
        ids.subList(1, 4).forEach(id -> cronologia(id, aResponse().withStatus(503)));

        BackfillItemsService.Resultado cortada = backfill.correr(TODAS).orElseThrow();

        // Tres seguidas sin respuesta: no llega a pedir la quinta.
        assertThat(cortada).isEqualTo(new BackfillItemsService.Resultado(5, 1, 0, 3, 4, true));
        assertThat(conBuild(ids.get(1))).isZero();
        riot.verify(0, getRequestedFor(urlPathMatching("/lol/match/v5/matches/" + ids.get(4) + ".*")));

        ids.subList(1, 4).forEach(id -> cronologia(id, conEventos(id)));
        riot.resetRequests();
        assertThat(backfill.correr(TODAS).orElseThrow().completadas()).isEqualTo(4);
        riot.verify(0, getRequestedFor(urlPathMatching("/lol/match/v5/matches/" + ids.get(0) + ".*")));
    }

    @Test
    void unaPartidaConProblemasNoTrabaElBackfillDeLasDemas() {
        List<String> ids = viejas("6917", 5);
        cronologia(ids.get(0), aResponse().withStatus(503));
        cronologia(ids.get(1), okJson("{\"info\":{\"frames\":{}}}"));
        cronologia(ids.get(2), aResponse().withStatus(400));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(3))).willReturn(okJson("no es json")));

        BackfillItemsService.Resultado r = backfill.correr(TODAS).orElseThrow();

        assertThat(r).isEqualTo(new BackfillItemsService.Resultado(5, 1, 2, 2, 2, false));
        // Ilegible o rechazada: quedan las runas. Sin respuesta, o sin detalle: pendientes.
        for (String id : ids.subList(1, 3)) {
            assertThat(conBuild(id)).isEqualTo(10);
            assertThat(conOrden(id)).isZero();
            assertThat(revisada(id)).isTrue();
        }
        assertThat(revisada(ids.get(0))).isFalse();
        assertThat(revisada(ids.get(3))).isFalse();
        verificarCompleta(ids.get(4));
    }

    @Test
    void siSeCortaLaDescargaDeUnaCronologiaLaPartidaQuedaPendiente() {
        List<String> ids = viejas("6918", 2);
        cronologia(ids.get(0), aResponse().withStatus(200).withFault(Fault.MALFORMED_RESPONSE_CHUNK));

        assertThat(backfill.correr(TODAS).orElseThrow()).isEqualTo(new BackfillItemsService.Resultado(2, 1, 0, 1, 1, false));

        assertThat(revisada(ids.get(0))).isFalse();
    }

    @Test
    void siNingunPuuidCoincideLaPartidaNoSeMarca() {
        String id = viejas("6915", 1).getFirst();
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(
                PartidasDePrueba.jsonCompleto(id, "puuid-otra-key", null, null).replace("la2-6915", "otra-6915"))));

        assertThat(backfill.correr(TODAS).orElseThrow().errores()).isEqualTo(1);

        assertThat(conBuild(id)).isZero();
        assertThat(revisada(id)).isFalse();
    }

    @Test
    void laSimulacionSoloCuentaYNoCorreMientrasOtroBackfillTieneElBloqueo(CapturedOutput salida) {
        String id = viejas("6916", 1).getFirst();

        assertThat(backfill.correr(new BackfillItemsService.Opciones(true, null)).orElseThrow().pendientes()).isEqualTo(1);
        try (var bloqueo = bloqueos.bloquear().orElseThrow()) {
            assertThat(backfill.correr(TODAS)).isEmpty();
        }

        assertThat(riot.getAllServeEvents()).isEmpty();
        assertThat(revisada(id)).isFalse();
        assertThat(salida.getAll()).contains("Backfill de la build").doesNotContain(id).doesNotContain(puuid(id));
    }
}
