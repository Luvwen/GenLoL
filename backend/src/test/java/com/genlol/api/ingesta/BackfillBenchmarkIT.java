package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Backfill de los benchmarks (KAN-81): reanudable, idempotente y sin contar dos veces lo ya acumulado. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class BackfillBenchmarkIT {

    private static final String[] ROLES = {"TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY"};

    @Autowired
    BackfillBenchmarkService backfill;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    /** Partida evaluable guardada "a mano" (como las anteriores a KAN-81): sin marca de benchmark. */
    private long partidaSinAcumular(String riotId, String prefijo) {
        // Una transacción: la cantidad de Participantes se verifica al confirmar.
        return tx.execute(s -> insertarPartida(riotId, prefijo));
    }

    private long insertarPartida(String riotId, String prefijo) {
        long partida = jdbc.queryForObject("""
                INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                VALUES (?, 'la2', 420, '2026-01-01T00:00:00Z', 1800, '16.1') RETURNING id""", Long.class, riotId);
        for (int i = 0; i < 10; i++) {
            long perfil = jdbc.queryForObject("""
                    INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES (?, 'la2', ?, 'LAS')
                    RETURNING id""", Long.class, prefijo + "-" + i, "J" + i);
            jdbc.update("""
                    INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, abandono, asesinatos,
                        muertes, asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones, barones)
                    VALUES (?, ?, ?, ?, 1, ?, false, 3, 3, 6, 180, 10000, 15000, 20, 5000, 0, 0, 0)""",
                    partida, perfil, i < 5 ? 100 : 200, ROLES[i % 5], i < 5);
            if (i == 0) {
                // Tier EMERALD solo para el primer jugador de esta Partida.
                jdbc.update("INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, lp, victorias, derrotas, registrado_en) "
                        + "VALUES (?, 420, 'EMERALD', 10, 1, 1, '2025-12-01T00:00:00Z')", perfil);
            }
        }
        return partida;
    }

    private List<Map<String, Object>> totales() {
        return jdbc.queryForList("""
                SELECT 'T' AS t, tier_codigo || rol_codigo || metrica_codigo AS k, suma, cantidad FROM benchmark_tier_rol
                UNION ALL SELECT 'R', rol_codigo || metrica_codigo, suma, cantidad FROM benchmark_rol ORDER BY 1, 2""");
    }

    @Test
    void correrDosVecesDejaLosMismosTotalesYNoCuentaDeMasLoYaAcumulado() {
        long id = partidaSinAcumular("LA2_82001", "bf1");
        long emeraldAntes = jdbc.queryForObject("SELECT coalesce(sum(cantidad), 0) FROM benchmark_tier_rol "
                + "WHERE tier_codigo = 'EMERALD'", Long.class);

        // Dry-run: cuenta pero no escribe.
        var simulacion = backfill.correr(new BackfillItemsService.Opciones(true, null)).orElseThrow();
        assertThat(simulacion.pendientes()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM benchmark_partida WHERE partida_id = ?", Integer.class, id)).isZero();

        var primera = backfill.correr(new BackfillItemsService.Opciones(false, null)).orElseThrow();
        assertThat(primera.errores()).isZero();
        assertThat(primera.restantes()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM benchmark_partida WHERE partida_id = ?", Integer.class, id)).isEqualTo(1);
        // Un participante con tier EMERALD (TOP) y 7 Métricas.
        assertThat(jdbc.queryForObject("SELECT sum(cantidad) FROM benchmark_tier_rol WHERE tier_codigo = 'EMERALD' "
                + "AND metrica_codigo = 'KDA'", Long.class)).isEqualTo(1 + (emeraldAntes / 7));
        List<Map<String, Object>> despuesDeLaPrimera = totales();

        var segunda = backfill.correr(new BackfillItemsService.Opciones(false, null)).orElseThrow();
        assertThat(segunda.pendientes()).isZero();
        assertThat(totales()).isEqualTo(despuesDeLaPrimera);
    }

    @Test
    void elMaximoLimitaLasPartidasProcesadasYSeReanuda() {
        partidaSinAcumular("LA2_82002", "bf2");
        partidaSinAcumular("LA2_82003", "bf3");
        long pendientesAntes = backfill.correr(new BackfillItemsService.Opciones(true, null)).orElseThrow().pendientes();

        var parcial = backfill.correr(new BackfillItemsService.Opciones(false, 1)).orElseThrow();
        assertThat(parcial.completadas() + parcial.omitidas()).isEqualTo(1);
        assertThat(parcial.restantes()).isEqualTo(pendientesAntes - 1);

        var resto = backfill.correr(new BackfillItemsService.Opciones(false, null)).orElseThrow();
        assertThat(resto.restantes()).isZero();
    }
}
