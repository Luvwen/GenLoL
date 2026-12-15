package com.genlol.api.ingesta;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.evaluacion.EvaluacionService;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Cada Partida importada queda evaluada con la Fórmula vigente (KAN-16, KAN-17). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class EvaluacionAlImportarIT {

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
    EvaluacionService evaluacion;

    @Autowired
    JdbcTemplate jdbc;

    private void importar(String nombre, String puuid, String partidaId, String json) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson("[\"" + partidaId + "\"]")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + partidaId)).willReturn(okJson(json)));
        importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2);
    }

    private List<Map<String, Object>> evaluaciones(String partidaId) {
        return jdbc.queryForList("""
                SELECT e.nota, e.puesto, x.abandono, x.asesinatos, v.codigo
                  FROM evaluacion e JOIN participante x ON x.id = e.participante_id
                  JOIN partida p ON p.id = x.partida_id JOIN formula_version v ON v.id = e.formula_version_id
                 WHERE p.riot_id = ? AND v.vigente ORDER BY e.puesto""", partidaId);
    }

    @Test
    void laFormulaV1EstaVigenteConCurvaLinealYSusPesosSumanCienPorRol() {
        // KAN-76: tras V18 la vigente vuelve a ser v1 (promedio = 5), y es la única.
        assertThat(jdbc.queryForList("SELECT codigo, curva FROM formula_version WHERE vigente"))
                .containsExactly(Map.of("codigo", "v1", "curva", "LINEAL"));
        assertThat(jdbc.queryForList("""
                SELECT p.rol, sum(p.peso) AS total, count(*) AS metricas
                  FROM formula_peso p JOIN formula_version v ON v.id = p.formula_version_id
                 WHERE v.codigo = 'v1' AND v.vigente GROUP BY p.rol""")).hasSize(5)
                .allSatisfy(fila -> {
                    assertThat((BigDecimal) fila.get("total")).isEqualByComparingTo("100");
                    assertThat(((Number) fila.get("metricas")).intValue()).isEqualTo(7);
                });
    }

    @Test
    void laFormulaV1CargaCadaPesoDeLaTablaValidada() {
        // Rol: KDA, part. kills, % daño, oro/min, CS/min, visión, objetivos (oro/CS 50/50).
        Map<String, double[]> tabla = Map.of(
                "TOP", new double[] {15, 10, 20, 12.5, 12.5, 10, 20},
                "JUNGLE", new double[] {15, 20, 10, 7.5, 7.5, 10, 30},
                "MIDDLE", new double[] {15, 15, 25, 12.5, 12.5, 5, 15},
                "BOTTOM", new double[] {15, 10, 30, 15, 15, 5, 10},
                "UTILITY", new double[] {15, 25, 5, 2.5, 2.5, 35, 15});
        String[] metricas = {"KDA", "PARTICIPACION_KILLS", "PORCENTAJE_DANO", "ORO_POR_MINUTO", "CS_POR_MINUTO",
                "VISION", "OBJETIVOS"};
        int celdas = 0;
        for (var rol : tabla.entrySet()) {
            for (int i = 0; i < metricas.length; i++) {
                BigDecimal peso = jdbc.queryForObject("""
                        SELECT p.peso FROM formula_peso p JOIN formula_version v ON v.id = p.formula_version_id
                         WHERE v.codigo = 'v1' AND p.rol = ? AND p.metrica_codigo = ?""", BigDecimal.class,
                        rol.getKey(), metricas[i]);
                assertThat(peso).as(rol.getKey() + " " + metricas[i]).isEqualByComparingTo(BigDecimal.valueOf(rol.getValue()[i]));
                celdas++;
            }
        }
        assertThat(celdas).isEqualTo(35);
    }

    @Test
    void laFormulaV2TieneLosPesosDeV1YLaCurvaSuave() {
        String pesos = """
                SELECT p.rol, p.metrica_codigo, p.peso FROM formula_peso p JOIN formula_version v ON v.id = p.formula_version_id
                 WHERE v.codigo = ? ORDER BY 1, 2""";
        assertThat(jdbc.queryForList(pesos, "v2")).hasSize(35).isEqualTo(jdbc.queryForList(pesos, "v1"));
        String curva = "SELECT curva FROM formula_version WHERE codigo = ?";
        assertThat(jdbc.queryForObject(curva, String.class, "v1")).isEqualTo("LINEAL");
        assertThat(jdbc.queryForObject(curva, String.class, "v2")).isEqualTo("SUAVE");
    }

    @Test
    void unaPartidaRankedQuedaEvaluadaConNotaPuestoYVersion() {
        importar("Evalua", "puuid-evalua", "LA2_61000", PartidasDePrueba.jsonVariado("LA2_61000", "puuid-evalua", 420, -1));

        var filas = evaluaciones("LA2_61000");

        assertThat(filas).hasSize(10);
        assertThat(filas).extracting(f -> ((Number) f.get("puesto")).intValue()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(filas).allSatisfy(f -> {
            assertThat((BigDecimal) f.get("nota")).isBetween(BigDecimal.ZERO, BigDecimal.TEN);
            assertThat(f.get("codigo")).isEqualTo("v1");
        });
        // El que más hizo (9 kills) queda 1°, el que menos (0 kills) queda 10°.
        assertThat(((Number) filas.getFirst().get("asesinatos")).intValue()).isEqualTo(9);
        assertThat(((Number) filas.getLast().get("asesinatos")).intValue()).isZero();
    }

    @Test
    void conUnAbandonoQuedaSinNotaUltimoYLaPartidaMarcada() {
        importar("Marcada", "puuid-marcada", "LA2_62000", PartidasDePrueba.jsonVariado("LA2_62000", "puuid-marcada", 420, 9));

        var filas = evaluaciones("LA2_62000");

        assertThat(filas).hasSize(10);
        assertThat(filas.getLast().get("abandono")).isEqualTo(true);
        assertThat(filas.getLast().get("nota")).isNull();
        assertThat(((Number) filas.getLast().get("puesto")).intValue()).isEqualTo(10);
        assertThat(jdbc.queryForObject("""
                SELECT e.marcada FROM partida_estado e JOIN partida p ON p.id = e.partida_id WHERE p.riot_id = ?""",
                Boolean.class, "LA2_62000")).isTrue();
    }

    @Test
    void aramYRemakeNoSeEvaluan() {
        importar("Aram", "puuid-aram", "LA2_63000", PartidasDePrueba.jsonVariado("LA2_63000", "puuid-aram", 450, -1));
        importar("Remake", "puuid-remake", "LA2_64000", PartidasDePrueba.jsonVariado("LA2_64000", "puuid-remake", 420, -1)
                .replace("\"gameEndedInEarlySurrender\":false", "\"gameEndedInEarlySurrender\":true")
                .replace("\"gameDuration\":1800", "\"gameDuration\":200"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM partida WHERE riot_id IN ('LA2_63000', 'LA2_64000')", Integer.class))
                .isEqualTo(2);
        assertThat(evaluaciones("LA2_63000")).isEmpty();
        assertThat(evaluaciones("LA2_64000")).isEmpty();
    }

    private List<Map<String, Object>> desglose(String partidaId) {
        return jdbc.queryForList("""
                SELECT d.metrica_codigo, d.valor, d.referencia, d.clasificacion, x.abandono, v.codigo
                  FROM desglose d JOIN participante x ON x.id = d.participante_id
                  JOIN partida p ON p.id = x.partida_id JOIN formula_version v ON v.id = d.formula_version_id
                 WHERE p.riot_id = ? AND v.vigente""", partidaId);
    }

    @Test
    void cadaParticipanteConNotaTieneSuDesgloseDeSieteMetricas() {
        importar("Desglosa", "puuid-desglosa", "LA2_66000", PartidasDePrueba.jsonVariado("LA2_66000", "puuid-desglosa", 420, -1));

        var filas = desglose("LA2_66000");

        assertThat(filas).hasSize(70).allSatisfy(f -> {
            assertThat(f.get("clasificacion")).isNull();
            assertThat(f.get("codigo")).isEqualTo("v1");
        });
        assertThat(filas).extracting(f -> f.get("metrica_codigo")).containsOnly("KDA", "PARTICIPACION_KILLS",
                "PORCENTAJE_DANO", "ORO_POR_MINUTO", "CS_POR_MINUTO", "VISION", "OBJETIVOS");
        // Visión del jugador 9 (10 + 27 = 37) contra la de los otros 9: (10 + 13 + ... + 34) / 9 = 22.
        assertThat(jdbc.queryForObject("""
                SELECT d.referencia FROM desglose d JOIN participante x ON x.id = d.participante_id
                  JOIN partida p ON p.id = x.partida_id JOIN formula_version v ON v.id = d.formula_version_id
                 WHERE p.riot_id = 'LA2_66000' AND x.asesinatos = 9 AND d.metrica_codigo = 'VISION' AND v.vigente""",
                BigDecimal.class)).isEqualByComparingTo("22");
    }

    @Test
    void elQueAbandonaYLasPartidasSinNotaNoTienenDesglose() {
        importar("SinDesg", "puuid-sindesg", "LA2_67000", PartidasDePrueba.jsonVariado("LA2_67000", "puuid-sindesg", 420, 9));
        importar("AramDesg", "puuid-aramdesg", "LA2_68000", PartidasDePrueba.jsonVariado("LA2_68000", "puuid-aramdesg", 450, -1));

        assertThat(desglose("LA2_67000")).hasSize(63).allSatisfy(f -> assertThat(f.get("abandono")).isEqualTo(false));
        assertThat(desglose("LA2_68000")).isEmpty();
    }

    @Test
    void reevaluarConLaMismaVersionDaLoMismoYNoDuplica() {
        importar("Repite", "puuid-repite", "LA2_65000", PartidasDePrueba.jsonVariado("LA2_65000", "puuid-repite", 420, -1));
        var antes = evaluaciones("LA2_65000");
        long partidaId = jdbc.queryForObject("SELECT id FROM partida WHERE riot_id = 'LA2_65000'", Long.class);

        var desgloseAntes = desglose("LA2_65000");

        assertThat(evaluacion.evaluar(partidaId)).isEqualTo(10);

        assertThat(evaluaciones("LA2_65000")).isEqualTo(antes);
        assertThat(desglose("LA2_65000")).containsExactlyInAnyOrderElementsOf(desgloseAntes);
    }
}
