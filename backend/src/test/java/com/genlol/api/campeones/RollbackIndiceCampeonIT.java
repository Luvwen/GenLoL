package com.genlol.api.campeones;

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

/** V24 y su script de reversión, en una base propia: aplicar y revertir solo toca ese índice. */
@Testcontainers(disabledWithoutDocker = true)
class RollbackIndiceCampeonIT {

    @Test
    void v24CreaElIndiceYElScriptDeReversionEliminaSoloEse() throws Exception {
        try (var postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))) {
            postgres.start();
            var datos = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(datos)
                    .locations("classpath:db/migration", "classpath:db/test-callback")
                    .placeholders(java.util.Map.of("app_role", "genlol_test_app"))
                    .load().migrate();
            var jdbc = new JdbcTemplate(datos);
            List<String> antes = indices(jdbc);
            assertThat(antes).contains("participante_campeon_rol_idx");
            assertThat(jdbc.queryForObject("SELECT indexdef FROM pg_indexes WHERE indexname = "
                    + "'participante_campeon_rol_idx'", String.class)).contains("(campeon_id, rol)");

            try (Connection conexion = datos.getConnection()) {
                ScriptUtils.executeSqlScript(conexion,
                        new EncodedResource(new ClassPathResource("db/rollback/revert_V24__indice_participante_campeon.sql"),
                                StandardCharsets.UTF_8));
            }

            assertThat(indices(jdbc)).containsExactlyInAnyOrderElementsOf(
                    antes.stream().filter(i -> !i.equals("participante_campeon_rol_idx")).toList());
        }
    }

    private static List<String> indices(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'public'", String.class);
    }
}
