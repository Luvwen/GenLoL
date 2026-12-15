package com.genlol.api.ingesta;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.evaluacion.Curva;
import com.genlol.api.evaluacion.EvaluacionService;
import com.genlol.api.evaluacion.Formula;
import com.genlol.api.evaluacion.Metrica;
import com.genlol.api.evaluacion.RecalculoService;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

/** Recálculo de Notas al publicar una Fórmula nueva (KAN-19). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class RecalculoIT {

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        // Lotes chicos: el recálculo tiene que recorrer varios.
        registro.add("genlol.evaluacion.recalculo.lote", () -> "2");
    }

    @Autowired
    ImportacionService importacion;

    @Autowired
    EvaluacionService evaluacion;

    @Autowired
    RecalculoService recalculo;

    @Autowired
    JdbcTemplate jdbc;

    private static int perfiles;

    /** Importa las Partidas de un Perfil nuevo. Cada id = (riotId, cola, índice de quien abandona o -1). */
    private void importar(Object[]... partidas) {
        String nombre = "Recalc" + (++perfiles);
        String puuid = "puuid-recalc-" + perfiles;
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        String ids = Arrays.stream(partidas).map(p -> "\"" + p[0] + "\"").collect(Collectors.joining(","));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson("[" + ids + "]")));
        for (Object[] p : partidas) {
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + p[0])).willReturn(
                    okJson(PartidasDePrueba.jsonVariado((String) p[0], puuid, (Integer) p[1], (Integer) p[2]))));
        }
        importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2);
    }

    private static Object[] partida(String id, int cola, int abandona) {
        return new Object[] {id, cola, abandona};
    }

    /** Publica v2 en caliente: mismos pesos que v1 salvo que todo el peso va al KDA. */
    @BeforeEach
    void publicarV2() {
        jdbc.update("INSERT INTO formula_version (codigo) VALUES ('v2-test') ON CONFLICT (codigo) DO NOTHING");
        jdbc.update("""
                INSERT INTO formula_peso (formula_version_id, rol, metrica_codigo, peso)
                SELECT v2.id, p.rol, p.metrica_codigo, CASE WHEN p.metrica_codigo = 'KDA' THEN 100 ELSE 0 END
                  FROM formula_peso p JOIN formula_version v1 ON v1.id = p.formula_version_id AND v1.codigo = 'v1'
                 CROSS JOIN formula_version v2 WHERE v2.codigo = 'v2-test'
                ON CONFLICT DO NOTHING""");
    }

    private void cambiarVigenteA(String codigo) {
        jdbc.update("UPDATE formula_version SET vigente = false WHERE vigente");
        jdbc.update("UPDATE formula_version SET vigente = true, recalculada_en = NULL WHERE codigo = ?", codigo);
        evaluacion.invalidarFormula();
    }

    @AfterEach
    void volverAV1() {
        jdbc.update("UPDATE formula_version SET vigente = false WHERE vigente");
        jdbc.update("UPDATE formula_version SET vigente = true, recalculada_en = now() WHERE codigo = 'v1'");
        evaluacion.invalidarFormula();
    }

    private long sinV2() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM evaluacion e1 JOIN formula_version v1 ON v1.id = e1.formula_version_id AND v1.codigo = 'v1'
                 WHERE NOT EXISTS (SELECT 1 FROM evaluacion e2 JOIN formula_version v2 ON v2.id = e2.formula_version_id
                                    WHERE v2.codigo = 'v2-test' AND e2.participante_id = e1.participante_id)""", Long.class);
    }

    private List<Map<String, Object>> notas(String partidaId, String version) {
        return jdbc.queryForList("""
                SELECT x.id, e.nota, e.puesto FROM evaluacion e JOIN participante x ON x.id = e.participante_id
                  JOIN partida p ON p.id = x.partida_id JOIN formula_version v ON v.id = e.formula_version_id
                 WHERE p.riot_id = ? AND v.codigo = ? ORDER BY x.id""", partidaId, version);
    }

    private long filas(String tabla, String partidaId, String version) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabla + " t JOIN participante x ON x.id = t.participante_id"
                + " JOIN partida p ON p.id = x.partida_id JOIN formula_version v ON v.id = t.formula_version_id"
                + " WHERE p.riot_id = ? AND v.codigo = ?", Long.class, partidaId, version);
    }

    private String versionDeLectura() {
        return jdbc.queryForObject("""
                SELECT codigo FROM formula_version WHERE recalculada_en IS NOT NULL
                 ORDER BY recalculada_en DESC, id DESC LIMIT 1""", String.class);
    }

    @Test
    void trasRecalcularTodasLasNotasTienenLaVersionNuevaConPuestoYDesglose() {
        importar(partida("LA2_71000", 420, -1), partida("LA2_71001", 420, 3), partida("LA2_71002", 450, -1),
                partida("LA2_71003", 420, -1), partida("LA2_71004", 440, -1));
        cambiarVigenteA("v2-test");

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado.completo()).isTrue();
        assertThat(resultado.recalculadas()).isGreaterThanOrEqualTo(4);
        assertThat(sinV2()).isZero();
        assertThat(versionDeLectura()).isEqualTo("v2-test");
        // Puestos y Desglose recalculados; la versión anterior se conserva (ADR 0002).
        assertThat(notas("LA2_71000", "v2-test")).hasSize(10).extracting(f -> f.get("puesto"))
                .containsExactlyInAnyOrder(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(filas("desglose", "LA2_71000", "v2-test")).isEqualTo(70);
        assertThat(filas("desglose", "LA2_71001", "v2-test")).isEqualTo(63);
        assertThat(notas("LA2_71000", "v1")).hasSize(10);
        // Con todo el peso al KDA las Notas cambian.
        assertThat(notas("LA2_71000", "v2-test")).isNotEqualTo(notas("LA2_71000", "v1"));
        // La Partida de ARAM sigue sin Nota.
        assertThat(filas("evaluacion", "LA2_71002", "v2-test")).isZero();
    }

    @Test
    void recalcularDosVecesDaLoMismo() {
        importar(partida("LA2_72000", 420, -1), partida("LA2_72001", 420, 5));
        cambiarVigenteA("v2-test");
        recalculo.recalcular();
        var notas = notas("LA2_72000", "v2-test");
        var desglose = jdbc.queryForList("""
                SELECT d.participante_id, d.metrica_codigo, d.valor, d.referencia FROM desglose d
                  JOIN participante x ON x.id = d.participante_id JOIN partida p ON p.id = x.partida_id
                 WHERE p.riot_id = 'LA2_72001' ORDER BY 1, 2""");

        var segunda = recalculo.recalcular().orElseThrow();

        assertThat(segunda).isEqualTo(new RecalculoService.Resultado("v2-test", 0, 0, 0, true));
        assertThat(notas("LA2_72000", "v2-test")).isEqualTo(notas);
        assertThat(jdbc.queryForList("""
                SELECT d.participante_id, d.metrica_codigo, d.valor, d.referencia FROM desglose d
                  JOIN participante x ON x.id = d.participante_id JOIN partida p ON p.id = x.partida_id
                 WHERE p.riot_id = 'LA2_72001' ORDER BY 1, 2""")).isEqualTo(desglose);
    }

    /** La Fórmula tal como está en la base, para recalcular una Partida igual que lo haría el servicio. */
    private Formula formula(String codigo) {
        var pesos = new HashMap<String, Map<Metrica, Double>>();
        short[] id = new short[1];
        String[] curva = new String[1];
        jdbc.query("""
                SELECT v.id, v.curva, p.rol, p.metrica_codigo, p.peso FROM formula_peso p
                  JOIN formula_version v ON v.id = p.formula_version_id WHERE v.codigo = ?""", rs -> {
            id[0] = rs.getShort("id");
            curva[0] = rs.getString("curva");
            pesos.computeIfAbsent(rs.getString("rol"), r -> new EnumMap<>(Metrica.class))
                    .put(Metrica.valueOf(rs.getString("metrica_codigo")), rs.getBigDecimal("peso").doubleValue());
        }, codigo);
        return new Formula(id[0], codigo, pesos, Curva.valueOf(curva[0]));
    }

    private Timestamp calculadaEn(long partidaId, String version) {
        return jdbc.queryForObject("""
                SELECT max(e.calculada_en) FROM evaluacion e JOIN participante x ON x.id = e.participante_id
                  JOIN formula_version v ON v.id = e.formula_version_id WHERE x.partida_id = ? AND v.codigo = ?""",
                Timestamp.class, partidaId, version);
    }

    @Test
    void retomaSinReprocesarLasPartidasYaRecalculadas() {
        importar(partida("LA2_73000", 420, -1), partida("LA2_73001", 420, -1), partida("LA2_73002", 420, -1));
        cambiarVigenteA("v2-test");
        long pendientes = jdbc.queryForObject("""
                SELECT count(*) FROM partida p JOIN cola c ON c.id = p.cola_id WHERE c.evaluable AND NOT p.es_remake
                   AND NOT EXISTS (SELECT 1 FROM participante x JOIN evaluacion e ON e.participante_id = x.id
                                    JOIN formula_version v ON v.id = e.formula_version_id
                                   WHERE x.partida_id = p.id AND v.codigo = 'v2-test')""", Long.class);
        // Una corrida anterior se cortó después de recalcular la primera Partida (igual que lo hace el servicio).
        long primera = jdbc.queryForObject("SELECT id FROM partida WHERE riot_id = 'LA2_73000'", Long.class);
        evaluacion.evaluarCon(primera, formula("v2-test"));
        Timestamp yaRecalculada = calculadaEn(primera, "v2-test");

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado.pendientes()).isEqualTo(pendientes - 1);
        assertThat(resultado.recalculadas()).isEqualTo((int) (pendientes - 1));
        assertThat(resultado.completo()).isTrue();
        assertThat(calculadaEn(primera, "v2-test")).isEqualTo(yaRecalculada);
        assertThat(filas("desglose", "LA2_73000", "v2-test")).isEqualTo(70);
        assertThat(sinV2()).isZero();
    }

    @Test
    void volverALaVersionAnteriorLaRecuperaParaLecturaYConservaLaNueva() {
        importar(partida("LA2_75000", 420, -1));
        cambiarVigenteA("v2-test");
        recalculo.recalcular();
        assertThat(versionDeLectura()).isEqualTo("v2-test");
        // Llega una Partida evaluada solo con v2 y se vuelve atrás.
        importar(partida("LA2_75001", 420, -1));
        jdbc.update("UPDATE formula_version SET vigente = false WHERE vigente");
        jdbc.update("UPDATE formula_version SET vigente = true WHERE codigo = 'v1'");

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado.completo()).isTrue();
        assertThat(versionDeLectura()).isEqualTo("v1");
        assertThat(notas("LA2_75001", "v1")).hasSize(10);
        assertThat(notas("LA2_75000", "v2-test")).hasSize(10);
    }

    /** La v2 real (V16, KAN-67): sube las Notas, conserva los Puestos y se puede volver a v1. */
    @Test
    void laV2SubeLasNotasSinCambiarLosPuestosYSePuedeVolverAV1() {
        importar(partida("LA2_76000", 420, -1), partida("LA2_76001", 420, 4));
        var v1 = notas("LA2_76000", "v1");
        cambiarVigenteA("v2");
        assertThat(versionDeLectura()).isEqualTo("v1");

        assertThat(recalculo.recalcular().orElseThrow().completo()).isTrue();

        assertThat(versionDeLectura()).isEqualTo("v2");
        var v2 = notas("LA2_76000", "v2");
        assertThat(v2).extracting(f -> f.get("puesto")).isEqualTo(v1.stream().map(f -> f.get("puesto")).toList());
        for (int i = 0; i < v1.size(); i++) {
            assertThat((BigDecimal) v2.get(i).get("nota")).isGreaterThan((BigDecimal) v1.get(i).get("nota"));
        }
        assertThat(filas("desglose", "LA2_76001", "v2")).isEqualTo(63);

        // Reversión: v1 vuelve a ser la de lectura, con sus Notas intactas y sin borrar las de v2.
        jdbc.update("UPDATE formula_version SET vigente = false WHERE vigente");
        jdbc.update("UPDATE formula_version SET vigente = true WHERE codigo = 'v1'");
        assertThat(recalculo.recalcular().orElseThrow().completo()).isTrue();
        assertThat(versionDeLectura()).isEqualTo("v1");
        assertThat(notas("LA2_76000", "v1")).isEqualTo(v1);
        assertThat(notas("LA2_76000", "v2")).isEqualTo(v2);
    }

    /** KAN-76: V18 dejó v1 vigente; v2 sigue en la base, con su curva, y se puede reproducir. */
    @Test
    void trasV18LaVigenteEsV1ElRecalculoCompletaLasPartidasSoloConV2YEsIdempotente() {
        assertThat(jdbc.queryForList("SELECT codigo FROM formula_version WHERE vigente", String.class))
                .containsExactly("v1");
        assertThat(jdbc.queryForObject("SELECT curva FROM formula_version WHERE codigo = 'v1'", String.class))
                .isEqualTo("LINEAL");
        assertThat(jdbc.queryForObject("SELECT curva FROM formula_version WHERE codigo = 'v2'", String.class))
                .isEqualTo("SUAVE");
        assertThat(Curva.valueOf("SUAVE")).isEqualTo(Curva.SUAVE);

        // Estado previo a V18: v2 vigente y de lectura, con una Partida evaluada solo con v2.
        importar(partida("LA2_77000", 420, -1));
        cambiarVigenteA("v2");
        recalculo.recalcular();
        assertThat(versionDeLectura()).isEqualTo("v2");
        importar(partida("LA2_77001", 420, -1));
        // Con v2 como lectura la Partida nueva se evalúa solo con v2.
        assertThat(filas("evaluacion", "LA2_77001", "v1")).isZero();
        var v2 = notas("LA2_77001", "v2");

        // Lo que hace V18.
        jdbc.update("UPDATE formula_version SET vigente = false WHERE codigo = 'v2'");
        jdbc.update("UPDATE formula_version SET vigente = true WHERE codigo = 'v1'");
        evaluacion.invalidarFormula();
        assertThat(versionDeLectura()).isEqualTo("v2");

        var primera = recalculo.recalcular().orElseThrow();

        assertThat(primera.version()).isEqualTo("v1");
        assertThat(primera.completo()).isTrue();
        assertThat(primera.recalculadas()).isGreaterThanOrEqualTo(1);
        assertThat(versionDeLectura()).isEqualTo("v1");
        assertThat(notas("LA2_77001", "v1")).hasSize(10);
        var v1 = notas("LA2_77001", "v1");
        // v2 se conserva y la curva suave sube las Notas.
        assertThat(notas("LA2_77001", "v2")).isEqualTo(v2);
        for (int i = 0; i < v1.size(); i++) {
            assertThat((BigDecimal) v2.get(i).get("nota")).isGreaterThanOrEqualTo((BigDecimal) v1.get(i).get("nota"));
        }

        var segunda = recalculo.recalcular().orElseThrow();

        assertThat(segunda).isEqualTo(new RecalculoService.Resultado("v1", 0, 0, 0, true));
        assertThat(notas("LA2_77001", "v1")).isEqualTo(v1);
        assertThat(versionDeLectura()).isEqualTo("v1");
    }

    @Test
    void mientrasDuraElRecalculoLasPartidasNuevasSeEvaluanConAmbasVersiones() {
        cambiarVigenteA("v2-test");

        importar(partida("LA2_74000", 420, -1));

        assertThat(versionDeLectura()).isEqualTo("v1");
        assertThat(notas("LA2_74000", "v1")).hasSize(10);
        assertThat(notas("LA2_74000", "v2-test")).hasSize(10);
        assertThat(filas("desglose", "LA2_74000", "v1")).isEqualTo(70);

        var resultado = recalculo.recalcular().orElseThrow();

        // Ya estaba evaluada con v2: el recálculo no la toca y al terminar la lectura pasa a v2.
        assertThat(resultado.completo()).isTrue();
        assertThat(versionDeLectura()).isEqualTo("v2-test");
    }
}
