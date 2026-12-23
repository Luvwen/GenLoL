package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.riot.Plataforma;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * La muestra en su tope (20.000 Partidas): la lectura filtrada entra en los 2 s y se mide el tamaño por Partida
 * (ADR 0008). Cada Participante lleva 18 habilidades y 35 eventos de compra, como una Partida larga.
 */
@Testcontainers(disabledWithoutDocker = true)
class MuestraRendimientoIT {

    private static final Logger log = LoggerFactory.getLogger(MuestraRendimientoIT.class);
    private static final int PARTIDAS = 20_000;

    @Test
    void conLaMuestraLlenaLaLecturaQuedaBajoDosSegundos() {
        try (var postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))) {
            postgres.start();
            var datos = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(datos)
                    .locations("classpath:db/migration", "classpath:db/test-callback")
                    .placeholders(Map.of("app_role", "genlol_test_app"))
                    .load().migrate();
            var jdbc = new JdbcTemplate(datos);
            long vacia = jdbc.queryForObject("SELECT pg_database_size(current_database())", Long.class);
            jdbc.update("INSERT INTO muestra_partida (riot_id, region_codigo, dia, parche) "
                    + "SELECT 'LA2_' || (1500000000 + n), (ARRAY['la1','la2','na1','br1'])[n % 4 + 1], "
                    + "DATE '2026-12-01' + n % 20, '16.24' FROM generate_series(1, ?) n", PARTIDAS);
            // El campeón 1 está en la mitad de las Partidas: el caso más pesado de la lectura.
            jdbc.update("""
                    INSERT INTO muestra_participante
                    SELECT m.id, CASE WHEN i = 0 AND (m.id / 4) % 2 = 0 THEN 1 ELSE 2 + (m.id + i * 17) % 170 END,
                           (ARRAY['TOP','JUNGLE','MIDDLE','BOTTOM','UTILITY'])[i % 5 + 1], i < 5,
                           CASE WHEN i < 6 THEN 'MASTER' END, 4, 14, 8000, 8400,
                           '{8005,9111,9104,8014}', '{8473,8242}', '{5008,5010,5001}',
                           (SELECT array_agg((g % 4 + 1)::smallint) FROM generate_series(1, 18) g),
                           (SELECT array_agg(g * 50) FROM generate_series(1, 35) g),
                           (SELECT array_agg(1000 + g * 13) FROM generate_series(1, 35) g),
                           (SELECT array_agg(g % 9 = 0) FROM generate_series(1, 35) g)
                      FROM muestra_partida m CROSS JOIN generate_series(0, 9) i""");
            jdbc.execute("VACUUM ANALYZE");

            long bytes = jdbc.queryForObject("SELECT pg_total_relation_size('muestra_partida') "
                    + "+ pg_total_relation_size('muestra_participante')", Long.class);
            long base = jdbc.queryForObject("SELECT pg_database_size(current_database())", Long.class);
            var repositorio = new CampeonesRepositorio(jdbc);
            Duration peor = Duration.ZERO;
            for (var filtro : new Object[][] {{null, null}, {null, Plataforma.LA2}, {Tier.MASTER, null},
                    {Tier.MASTER, Plataforma.LA2}}) {
                long inicio = System.nanoTime();
                var porRol = repositorio.porRol(1, (Tier) filtro[0], (Plataforma) filtro[1]);
                Duration duracion = Duration.ofNanos(System.nanoTime() - inicio);
                assertThat(porRol).isNotEmpty();
                log.info("Muestra llena: tier={} región={} lectura={} ms", filtro[0], filtro[1], duracion.toMillis());
                peor = duracion.compareTo(peor) > 0 ? duracion : peor;
            }
            log.info("Muestra llena: {} bytes por partida, muestra {} MB, base vacía {} MB, base llena {} MB",
                    bytes / PARTIDAS, bytes / 1_048_576, vacia / 1_048_576, base / 1_048_576);
            assertThat(peor).isLessThan(Duration.ofSeconds(2));
            assertThat(base).isLessThan(350L * 1_048_576);
        }
    }
}
