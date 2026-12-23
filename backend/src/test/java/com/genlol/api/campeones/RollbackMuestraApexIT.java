package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** V25 (permisos, restricciones e índice) y su script de reversión, en una base propia. */
@Testcontainers(disabledWithoutDocker = true)
class RollbackMuestraApexIT {

    @Test
    void v25AplicaConPermisosDeLaAppYElScriptDeReversionEliminaSoloLaMuestra() throws Exception {
        try (var postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))) {
            postgres.start();
            var datos = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            Flyway.configure().dataSource(datos)
                    .locations("classpath:db/migration", "classpath:db/test-callback")
                    .placeholders(java.util.Map.of("app_role", "genlol_test_app"))
                    .load().migrate();
            var jdbc = new JdbcTemplate(datos);
            List<String> muestra = List.of("muestra_partida", "muestra_participante");
            assertThat(tablas(jdbc)).containsAll(muestra);
            for (String tabla : muestra) {
                for (String permiso : List.of("SELECT", "INSERT", "UPDATE", "DELETE")) {
                    assertThat(jdbc.queryForObject("SELECT has_table_privilege('genlol_test_app', ?, ?)",
                            Boolean.class, tabla, permiso)).as(tabla + " " + permiso).isTrue();
                }
            }
            assertThat(jdbc.queryForObject("SELECT has_sequence_privilege('genlol_test_app', "
                    + "pg_get_serial_sequence('muestra_partida', 'id'), 'USAGE')", Boolean.class)).isTrue();
            assertThat(jdbc.queryForObject("SELECT indexdef FROM pg_indexes WHERE indexname = "
                    + "'muestra_participante_campeon_rol_idx'", String.class)).contains("(campeon_id, rol)");

            jdbc.update("INSERT INTO muestra_partida (riot_id, region_codigo, dia) VALUES ('LA2_1', 'la2', now())");
            String insertar = "INSERT INTO muestra_participante (muestra_partida_id, campeon_id, gano, %s) "
                    + "SELECT id, 1, true, %s FROM muestra_partida";
            for (String[] malo : new String[][] {{"habilidades", "'{5}'"}, {"fragmentos", "'{1,2}'"},
                    {"evento_segundos", "'{1}'"}, {"runas_principales", "'{}'"}, {"hechizo1", "0"},
                    {"rol", "'MEDIO'"}, {"tier_codigo", "'MADERA'"}}) {
                assertThatThrownBy(() -> jdbc.update(insertar.formatted(malo[0], malo[1]))).as(malo[0])
                        .isInstanceOf(DataIntegrityViolationException.class);
            }
            List<String> antes = tablas(jdbc).stream().filter(t -> !muestra.contains(t)).toList();

            try (Connection conexion = datos.getConnection()) {
                ScriptUtils.executeSqlScript(conexion, new EncodedResource(
                        new ClassPathResource("db/rollback/revert_V25__muestra_apex.sql"), StandardCharsets.UTF_8));
            }

            assertThat(tablas(jdbc)).containsExactlyInAnyOrderElementsOf(antes);
        }
    }

    private static List<String> tablas(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);
    }
}
