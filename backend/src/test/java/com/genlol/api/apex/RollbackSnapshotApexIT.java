package com.genlol.api.apex;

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

/** V20 y su script de reversión, en una base propia: aplicar y revertir no toca el resto del esquema. */
@Testcontainers(disabledWithoutDocker = true)
class RollbackSnapshotApexIT {

    @Test
    void elScriptDeReversionEliminaLasTablasApexYDejaElRestoIntacto() throws Exception {
        try (var postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))) {
            postgres.start();
            var datos = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(datos)
                    .locations("classpath:db/migration", "classpath:db/test-callback")
                    .placeholders(java.util.Map.of("app_role", "genlol_test_app"))
                    .load().migrate();
            var jdbc = new JdbcTemplate(datos);
            List<String> apex = List.of("apex_snapshot", "apex_entrada", "apex_estado");
            assertThat(tablas(jdbc)).containsAll(apex);
            List<String> antes = tablas(jdbc).stream().filter(t -> !apex.contains(t)).toList();

            try (Connection conexion = datos.getConnection()) {
                ScriptUtils.executeSqlScript(conexion,
                        new EncodedResource(new ClassPathResource("db/rollback/V21__revert_snapshot_apex.sql"),
                                StandardCharsets.UTF_8));
            }

            assertThat(tablas(jdbc)).doesNotContainAnyElementsOf(apex).containsExactlyInAnyOrderElementsOf(antes);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM region", Integer.class)).isEqualTo(15);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM tier", Integer.class)).isEqualTo(10);
        }
    }

    private static List<String> tablas(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);
    }
}
