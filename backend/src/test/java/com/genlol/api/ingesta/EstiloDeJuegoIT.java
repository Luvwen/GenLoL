package com.genlol.api.ingesta;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Datos de estilo de juego por Participante de punta a punta (KAN-28). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class EstiloDeJuegoIT {

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void riotFalso(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
    }

    @Autowired
    ImportacionService importacion;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Flyway flyway;

    @Autowired
    DataSource dataSource;

    private static final String CHALLENGES = """
            "challenges":{"laneMinionsFirst10Minutes":70,"jungleCsBefore10Minutes":8,"takedownsFirstXMinutes":3,
            "killParticipation":0.5,"killsNearEnemyTurret":3}""";

    /** La Partida variada de prueba con los extras de estilo dados en cada Participante. */
    private static String conEstilo(String id, String puuid, String extras) {
        return PartidasDePrueba.jsonVariado(id, puuid, 420, -1).replace("\"baronKills\":0}", "\"baronKills\":0" + extras + "}");
    }

    private void importar(String nombre, String puuid, String partidaId, String json) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson("[\"" + partidaId + "\"]")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + partidaId)).willReturn(okJson(json)));
        importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2);
    }

    private Map<String, Object> rasgosDe(String partidaId, String puuid) {
        return jdbc.queryForMap("""
                SELECT x.rasgo_cs_10, x.rasgo_presion_temprana, x.rasgo_vision_colocada, x.rasgo_vision_negada,
                       x.rasgo_participacion_kills, x.rasgo_kills_bajo_torre, x.rasgo_muertes
                  FROM participante x JOIN partida p ON p.id = x.partida_id JOIN perfil f ON f.id = x.perfil_id
                 WHERE p.riot_id = ? AND f.puuid = ?""", partidaId, puuid);
    }

    @Test
    void unaPartidaCompletaGuardaLosSieteValoresSinLlamadasExtraARiot() {
        int antes = riot.findAll(getRequestedFor(urlPathMatching("/lol/match/v5/matches/LA2_81000"))).size();
        importar("Estilo", "puuid-estilo", "LA2_81000",
                conEstilo("LA2_81000", "puuid-estilo", ",\"wardsPlaced\":24,\"wardsKilled\":9,\"detectorWardsPlaced\":6," + CHALLENGES));

        Map<String, Object> r = rasgosDe("LA2_81000", "puuid-estilo");
        assertThat(r).doesNotContainValue(null);
        assertThat((Double) r.get("rasgo_cs_10")).isEqualTo(78);
        assertThat((Double) r.get("rasgo_vision_colocada")).isEqualTo(1.0);      // (24 + 6) / 30 min
        assertThat((Double) r.get("rasgo_participacion_kills")).isEqualTo(0.5);
        assertThat((Double) r.get("rasgo_muertes")).isEqualTo(10 / 30.0);          // el buscado muere 10 veces
        // Una sola llamada al detalle de la Partida: el estilo no pide nada más (ni timeline).
        assertThat(riot.findAll(getRequestedFor(urlPathMatching("/lol/match/v5/matches/LA2_81000"))).size() - antes)
                .isEqualTo(1);
        assertThat(riot.findAll(getRequestedFor(urlPathMatching(".*/timeline")))).isEmpty();
    }

    @Test
    void losDatosDeEstiloNoCambianLaNota() {
        importar("ConEstilo", "puuid-con-estilo", "LA2_84000", conEstilo("LA2_84000", "puuid-con-estilo",
                ",\"wardsPlaced\":24,\"wardsKilled\":9,\"detectorWardsPlaced\":6," + CHALLENGES));
        importar("SinEstilo", "puuid-sin-estilo", "LA2_85000", conEstilo("LA2_85000", "puuid-sin-estilo", ""));

        String notas = """
                SELECT e.nota FROM evaluacion e JOIN participante x ON x.id = e.participante_id
                  JOIN formula_version v ON v.id = e.formula_version_id AND v.vigente
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = ? ORDER BY e.puesto""";
        var conEstilo = jdbc.queryForList(notas, java.math.BigDecimal.class, "LA2_84000");
        assertThat(conEstilo).hasSize(10);
        assertThat(conEstilo).isEqualTo(jdbc.queryForList(notas, java.math.BigDecimal.class, "LA2_85000"));
    }

    @Test
    void unaPartidaSinChallengesSeImportaConLosRasgosNulos() {
        importar("SinChal", "puuid-sinchal", "LA2_82000", conEstilo("LA2_82000", "puuid-sinchal", ""));

        Map<String, Object> r = rasgosDe("LA2_82000", "puuid-sinchal");
        assertThat(r.get("rasgo_cs_10")).isNull();
        assertThat(r.get("rasgo_presion_temprana")).isNull();
        assertThat(r.get("rasgo_participacion_kills")).isNull();
        assertThat(r.get("rasgo_kills_bajo_torre")).isNull();
        assertThat(r.get("rasgo_vision_colocada")).isNull();       // tampoco vinieron los wards
        assertThat(r.get("rasgo_muertes")).isNotNull();             // sale de un campo base
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM evaluacion e JOIN participante x ON x.id = e.participante_id
                  JOIN formula_version v ON v.id = e.formula_version_id AND v.vigente
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = 'LA2_82000'""", Integer.class)).isEqualTo(10);
    }

    @Test
    void conChallengesParcialSeGuardaLoQueHay() {
        importar("Parcial", "puuid-parcial", "LA2_83000", conEstilo("LA2_83000", "puuid-parcial",
                ",\"wardsPlaced\":12,\"challenges\":{\"takedownsFirstXMinutes\":2,\"killParticipation\":\"n/a\"}"));

        Map<String, Object> r = rasgosDe("LA2_83000", "puuid-parcial");
        assertThat((Double) r.get("rasgo_presion_temprana")).isEqualTo(2);
        assertThat(r.get("rasgo_participacion_kills")).isNull();    // malformado
        assertThat(r.get("rasgo_cs_10")).isNull();
        assertThat(r.get("rasgo_vision_colocada")).isNull();        // falta detectorWardsPlaced
    }

    @Test
    void laMigracionSeAplicaSobreUnaBaseConDatosYLosDejaIntactosConLasColumnasNuevasNulas() throws Exception {
        String esquema = "kan28_migracion";
        // Una sola conexión para todo el test. Al final se resetea su search_path y se desaloja del
        // pool (Hikari no deshace un SET hecho por SQL): ningún otro test la vuelve a recibir.
        java.sql.Connection fisica = dataSource.getConnection();
        var conexion = new SingleConnectionDataSource(fisica, true);
        try {
            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).target("7").load().migrate();
            JdbcTemplate jdbc = new JdbcTemplate(conexion);
            jdbc.execute("SET search_path TO " + esquema);
            jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) "
                    + "SELECT 'mig-' || n, 'la2', 'Mig' || n, 'LAS' FROM generate_series(0, 9) n");
            // Una sola sentencia (una transacción): la cantidad de Participantes se verifica al confirmar.
            jdbc.update("""
                    WITH p AS (
                        INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                        VALUES ('LA2_MIG1', 'la2', 420, now(), 1800, '16.1') RETURNING id)
                    INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos, muertes,
                        asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones, barones)
                    SELECT p.id, f.id, 100, 'TOP', 1, true, 3, 2, 1, 150, 9000, 12000, 20, 3000, 1, 0, 0
                      FROM p CROSS JOIN perfil f""");

            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).load().migrate();

            jdbc.execute("SET search_path TO " + esquema);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM participante WHERE asesinatos = 3 AND cs = 150",
                    Integer.class)).isEqualTo(10);
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM participante
                     WHERE rasgo_cs_10 IS NULL AND rasgo_presion_temprana IS NULL AND rasgo_vision_colocada IS NULL
                       AND rasgo_vision_negada IS NULL AND rasgo_participacion_kills IS NULL
                       AND rasgo_kills_bajo_torre IS NULL AND rasgo_muertes IS NULL""", Integer.class)).isEqualTo(10);
            assertThat(jdbc.queryForList("""
                    SELECT is_nullable FROM information_schema.columns
                     WHERE table_schema = ? AND table_name = 'participante' AND column_name LIKE 'rasgo\\_%'""",
                    String.class, esquema)).hasSize(7).containsOnly("YES");
            // NaN, Infinity y negativos los rechaza la base aunque se escapen del código.
            for (String valor : new String[] {"'NaN'", "'Infinity'", "-1"}) {
                assertThat(jdbc.queryForObject("SELECT count(*) FROM participante", Integer.class)).isEqualTo(10);
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                        "UPDATE participante SET rasgo_muertes = " + valor + "::double precision"))
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            }
        } finally {
            new JdbcTemplate(conexion).execute("RESET search_path");
            dataSource.unwrap(com.zaxxer.hikari.HikariDataSource.class).evictConnection(fisica);
        }
        // Ninguna conexión del pool quedó apuntando al esquema de la prueba.
        for (int i = 0; i < 12; i++) {
            assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo("public");
        }
    }
}
