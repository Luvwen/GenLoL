package com.genlol.api.benchmark;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** V22 y su script de reversión, en una base propia: revertir borra solo las tablas de benchmarks. */
@Testcontainers(disabledWithoutDocker = true)
class RollbackBenchmarksIT {

    @Test
    void elScriptDeReversionEliminaLasTablasDeBenchmarksYDejaElRestoIntacto() throws Exception {
        try (var postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))) {
            postgres.start();
            var datos = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(datos)
                    .locations("classpath:db/migration", "classpath:db/test-callback")
                    .placeholders(java.util.Map.of("app_role", "genlol_test_app"))
                    .load().migrate();
            var jdbc = new JdbcTemplate(datos);
            List<String> benchmarks = List.of("benchmark_tier_rol", "benchmark_rol", "benchmark_partida");
            assertThat(tablas(jdbc)).containsAll(benchmarks);
            List<String> antes = tablas(jdbc).stream().filter(t -> !benchmarks.contains(t)).toList();

            try (Connection conexion = datos.getConnection()) {
                ScriptUtils.executeSqlScript(conexion,
                        new EncodedResource(new ClassPathResource("db/rollback/revert_V22__benchmarks_tier_rol.sql"),
                                StandardCharsets.UTF_8));
            }

            assertThat(tablas(jdbc)).doesNotContainAnyElementsOf(benchmarks).containsExactlyInAnyOrderElementsOf(antes);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM tier", Integer.class)).isEqualTo(10);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM metrica", Integer.class)).isEqualTo(7);
        }
    }

    private static List<String> tablas(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);
    }
}
