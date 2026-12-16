package com.genlol.api.modelo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicLong;

import com.genlol.api.TestcontainersConfiguration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Integridad del modelo contra Postgres real. El arranque del contexto ya prueba que las
 * migraciones aplican desde cero y que el esquema coincide con las entidades (ddl-auto=validate).
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class ModeloDatosIT {

    private static final AtomicLong SECUENCIA = new AtomicLong();
    private static final int COLA_SIN_CANTIDAD_FIJA = 9999;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    Flyway flyway;

    @Autowired
    javax.sql.DataSource dataSource;

    // --- helpers -----------------------------------------------------------

    private long perfil() {
        long n = SECUENCIA.incrementAndGet();
        return jdbc.queryForObject("""
                INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta)
                VALUES (?, 'la2', ?, 'LAS') RETURNING id""", Long.class, "puuid-" + n, "jugador" + n);
    }

    private long partida(int colaId) {
        long n = SECUENCIA.incrementAndGet();
        return jdbc.queryForObject("""
                INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                VALUES (?, 'la2', ?, now(), 1800, '16.1') RETURNING id""", Long.class, "LA2_" + n, colaId);
    }

    private long participante(long partidaId, long perfilId, boolean abandono) {
        return jdbc.queryForObject("""
                INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, abandono,
                    asesinatos, muertes, asistencias, cs, oro, dano_campeones, puntaje_vision,
                    dano_objetivos, torres, dragones, barones)
                VALUES (?, ?, 100, 'TOP', 1, true, ?, 1, 1, 1, 100, 8000, 15000, 20, 3000, 1, 0, 0)
                RETURNING id""", Long.class, partidaId, perfilId, abandono);
    }

    private short formulaVersion(String codigo, boolean vigente) {
        return jdbc.queryForObject(
                "INSERT INTO formula_version (codigo, vigente) VALUES (?, ?) RETURNING id",
                Short.class, codigo, vigente);
    }

    private long partidaConParticipantesSinCantidadFija() {
        jdbc.update("""
                INSERT INTO cola (id, nombre, evaluable, jugadores) VALUES (?, 'Test', false, NULL)
                ON CONFLICT (id) DO NOTHING""", COLA_SIN_CANTIDAD_FIJA);
        return partida(COLA_SIN_CANTIDAD_FIJA);
    }

    // --- migraciones -------------------------------------------------------

    @Test
    void lasMigracionesEstanAplicadasYReejecutarNoCambiaNada() {
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.info().applied()).hasSizeGreaterThanOrEqualTo(2);

        assertThat(flyway.migrate().migrationsExecuted).isZero();
        flyway.validate();
    }

    @Test
    void losCatalogosVienenCargados() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM region", Integer.class)).isEqualTo(15);
        assertThat(jdbc.queryForList("SELECT id FROM cola WHERE evaluable ORDER BY id", Integer.class))
                .containsExactly(400, 420, 440);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM metrica", Integer.class)).isEqualTo(7);
    }

    @Test
    void laMigracionCreaLasTablasDeBenchmarksYExigeCantidadPositiva() {
        assertThat(jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                 WHERE table_schema = 'public' AND table_name LIKE 'benchmark\\_%'""", String.class))
                .containsExactlyInAnyOrder("benchmark_tier_rol", "benchmark_rol", "benchmark_partida");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO benchmark_rol (rol_codigo, metrica_codigo, suma, cantidad) VALUES ('TOP', 'KDA', 1, 0)"""))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO benchmark_tier_rol (tier_codigo, rol_codigo, metrica_codigo, suma, cantidad)
                VALUES ('NO_EXISTE', 'TOP', 'KDA', 1, 1)""")).isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- unicidad ----------------------------------------------------------

    @Test
    void unPerfilEsUnicoPorPuuid() {
        jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES ('dup', 'la2', 'a', 'b')");

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES ('dup', 'na1', 'c', 'd')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unaPartidaNoSePuedeInsertarDosVeces() {
        partidaConParticipantesSinCantidadFija();
        jdbc.update("""
                INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                VALUES ('LA2_DUP', 'la2', ?, now(), 1200, '16.1')""", COLA_SIN_CANTIDAD_FIJA);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                VALUES ('LA2_DUP', 'la2', ?, now(), 1200, '16.1')""", COLA_SIN_CANTIDAD_FIJA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unPerfilApareceUnaSolaVezPorPartida() {
        long partida = partidaConParticipantesSinCantidadFija();
        long perfil = perfil();
        participante(partida, perfil, false);

        assertThatThrownBy(() -> participante(partida, perfil, false))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- cantidad de Participantes ----------------------------------------

    @Test
    void unaPartida5v5ConDiezParticipantesSeConfirma() {
        long partida = tx.execute(status -> {
            long id = partida(420);
            for (int i = 0; i < 10; i++) {
                participante(id, perfil(), false);
            }
            return id;
        });

        assertThat(jdbc.queryForObject("SELECT count(*) FROM participante WHERE partida_id = ?", Integer.class, partida))
                .isEqualTo(10);
    }

    @Test
    void unaPartida5v5ConNueveParticipantesNoSeConfirma() {
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            long id = partida(420);
            for (int i = 0; i < 9; i++) {
                participante(id, perfil(), false);
            }
        })).hasMessageContaining("exige 10");
    }

    // --- borrado en cascada -----------------------------------------------

    @Test
    void borrarUnaPartidaBorraSusParticipantesEvaluacionesYDesgloses() {
        long partida = partidaConParticipantesSinCantidadFija();
        long participante = participante(partida, perfil(), false);
        short version = formulaVersion("t-cascada", false);
        jdbc.update("INSERT INTO evaluacion (participante_id, formula_version_id, nota, puesto) VALUES (?, ?, 7.5, 1)",
                participante, version);
        jdbc.update("""
                INSERT INTO desglose (participante_id, formula_version_id, metrica_codigo, valor, referencia, clasificacion)
                VALUES (?, ?, 'KDA', 3.5, 2.1, 'FORTALEZA')""", participante, version);

        jdbc.update("DELETE FROM partida WHERE id = ?", partida);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM participante WHERE id = ?", Integer.class, participante)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM evaluacion WHERE participante_id = ?", Integer.class, participante)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM desglose WHERE participante_id = ?", Integer.class, participante)).isZero();
    }

    @Test
    void noSePuedeBorrarUnPerfilConParticipaciones() {
        long partida = partidaConParticipantesSinCantidadFija();
        long perfil = perfil();
        participante(partida, perfil, false);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM perfil WHERE id = ?", perfil))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- evaluación --------------------------------------------------------

    @Test
    void cadaEvaluacionReferenciaUnaVersionDeFormulaExistente() {
        long participante = participante(partidaConParticipantesSinCantidadFija(), perfil(), false);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO evaluacion (participante_id, formula_version_id, nota, puesto) VALUES (?, 32000, 5, 1)",
                participante)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void laNotaVaDeCeroADiezYUnAbandonoTienePuestoSinNota() {
        short version = formulaVersion("t-rango", false);
        long partida = partidaConParticipantesSinCantidadFija();
        long jugador = participante(partida, perfil(), false);
        long abandono = participante(partida, perfil(), true);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO evaluacion (participante_id, formula_version_id, nota, puesto) VALUES (?, ?, 10.5, 1)",
                jugador, version)).isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update("INSERT INTO evaluacion (participante_id, formula_version_id, nota, puesto) VALUES (?, ?, NULL, 2)",
                abandono, version);
        assertThat(jdbc.queryForObject("SELECT puesto FROM evaluacion WHERE participante_id = ?", Short.class, abandono))
                .isEqualTo((short) 2);
    }

    @Test
    void hayALoSumoUnaVersionDeFormulaVigente() {
        tx.executeWithoutResult(status -> {
            jdbc.update("UPDATE formula_version SET vigente = false");
            formulaVersion("t-vigente-1", true);
        });

        try {
            assertThatThrownBy(() -> formulaVersion("t-vigente-2", true))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            // Deja la vigente de la migración (v1, KAN-76) para los demás IT del mismo contenedor.
            tx.executeWithoutResult(status -> {
                jdbc.update("UPDATE formula_version SET vigente = false WHERE vigente");
                jdbc.update("UPDATE formula_version SET vigente = true WHERE codigo = 'v1'");
            });
        }
    }

    @Test
    void laCurvaDeUnaVersionEsLinealPorDefectoYSoloDeLaLista() {
        short version = formulaVersion("t-curva", false);

        assertThat(jdbc.queryForObject("SELECT curva FROM formula_version WHERE id = ?", String.class, version))
                .isEqualTo("LINEAL");
        assertThatThrownBy(() -> jdbc.update("UPDATE formula_version SET curva = 'OTRA' WHERE id = ?", version))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unaPartidaConAbandonoQuedaMarcada() {
        long conAbandono = partidaConParticipantesSinCantidadFija();
        participante(conAbandono, perfil(), true);
        long sinAbandono = partidaConParticipantesSinCantidadFija();
        participante(sinAbandono, perfil(), false);

        assertThat(jdbc.queryForObject("SELECT marcada FROM partida_estado WHERE partida_id = ?", Boolean.class, conAbandono)).isTrue();
        assertThat(jdbc.queryForObject("SELECT marcada FROM partida_estado WHERE partida_id = ?", Boolean.class, sinAbandono)).isFalse();
    }

    @Test
    void unaPartida5v5SinParticipantesNoSeConfirma() {
        assertThatThrownBy(() -> partida(420)).hasMessageContaining("exige 10");
    }

    @Test
    void cambiarLaColaAUna5v5RevalidaLaCantidad() {
        long partida = partidaConParticipantesSinCantidadFija();
        participante(partida, perfil(), false);

        assertThatThrownBy(() -> jdbc.update("UPDATE partida SET cola_id = 420 WHERE id = ?", partida))
                .hasMessageContaining("exige 10");
    }

    @Test
    void moverUnParticipanteRevalidaLaPartidaDeOrigen() {
        long origen = tx.execute(status -> {
            long id = partida(420);
            for (int i = 0; i < 10; i++) {
                participante(id, perfil(), false);
            }
            return id;
        });
        long destino = partidaConParticipantesSinCantidadFija();

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE participante SET partida_id = ? WHERE id = (SELECT min(id) FROM participante WHERE partida_id = ?)",
                destino, origen)).hasMessageContaining("tiene 9");
    }

    @Test
    void unaPartidaDeArenaLlevaDieciseisParticipantes() {
        tx.executeWithoutResult(status -> {
            long id = partida(1700);
            for (int i = 0; i < 16; i++) {
                participante(id, perfil(), false);
            }
        });

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            long id = partida(1700);
            for (int i = 0; i < 10; i++) {
                participante(id, perfil(), false);
            }
        })).hasMessageContaining("exige 16");
    }

    @Test
    void elPuestoNoSuperaLaCantidadDeParticipantes() {
        short version = formulaVersion("t-puesto", false);
        long partida = partidaConParticipantesSinCantidadFija();
        long jugador = participante(partida, perfil(), false);
        participante(partida, perfil(), false);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO evaluacion (participante_id, formula_version_id, nota, puesto) VALUES (?, ?, 5, 3)",
                jugador, version)).hasMessageContaining("mayor que los 2");
    }

    @Test
    void unRolInexistenteSeRechaza() {
        long partida = partidaConParticipantesSinCantidadFija();
        long participante = participante(partida, perfil(), false);

        assertThatThrownBy(() -> jdbc.update("UPDATE participante SET rol = 'MID' WHERE id = ?", participante))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // --- rol de la app -----------------------------------------------------

    private void comoRolApp(String sql, Object... args) {
        tx.executeWithoutResult(status -> {
            jdbc.execute("SET LOCAL ROLE genlol_test_app");
            jdbc.update(sql, args);
        });
    }

    @Test
    void elRolDeLaAppLeeYEscribeDatos() {
        comoRolApp("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES ('app-rol', 'la2', 'a', 'b')");
        comoRolApp("UPDATE perfil SET etiqueta = 'c' WHERE puuid = 'app-rol'");

        assertThat(jdbc.queryForObject("SELECT etiqueta FROM perfil WHERE puuid = 'app-rol'", String.class)).isEqualTo("c");
    }

    @Test
    void lasTablasDeMigracionesFuturasQuedanAccesiblesParaLaApp() {
        tx.executeWithoutResult(status -> {
            jdbc.execute("CREATE TABLE futura (id int)");
            jdbc.execute("SET LOCAL ROLE genlol_test_app");
            jdbc.update("INSERT INTO futura VALUES (1)");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM futura", Integer.class)).isEqualTo(1);
            status.setRollbackOnly();
        });
    }

    @Test
    void elRolDeLaAppNoPuedeCambiarElEsquema() {
        assertThatThrownBy(() -> comoRolApp("CREATE TABLE intrusa (id int)")).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> comoRolApp("DROP TABLE metrica")).rootCause().hasMessageContaining("must be owner");
        assertThatThrownBy(() -> comoRolApp("TRUNCATE partida CASCADE")).rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> comoRolApp("DELETE FROM flyway_schema_history")).rootCause().hasMessageContaining("permission denied");
    }

    // --- rango y temporadas (KAN-39) --------------------------------------

    @Test
    void elCatalogoDeTemporadasNoSeSolapaYTieneUnaSolaVigente() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM temporada WHERE fin IS NULL", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM temporada a JOIN temporada b ON a.codigo < b.codigo
                 WHERE a.inicio < COALESCE(b.fin, 'infinity') AND b.inicio < COALESCE(a.fin, 'infinity')""",
                Integer.class)).isZero();
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO temporada (codigo, nombre, inicio) VALUES ('X-ABIERTA', 'x', now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO temporada (codigo, nombre, inicio, fin) VALUES ('X-AL-REVES', 'x', now(), now() - interval '1 day')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void losTiersVienenEnOrden() {
        assertThat(jdbc.queryForList("SELECT codigo FROM tier ORDER BY orden", String.class)).containsExactly("IRON",
                "BRONZE", "SILVER", "GOLD", "PLATINUM", "EMERALD", "DIAMOND", "MASTER", "GRANDMASTER", "CHALLENGER");
    }

    @Test
    void unRegistroDeRangoRespetaSusRestricciones() {
        long perfil = perfil();
        String insertar = """
                INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas)
                VALUES (?, ?, ?, ?, ?, ?, ?)""";

        jdbc.update(insertar, perfil, 420, "GOLD", "II", 45, 30, 25);
        jdbc.update(insertar, perfil, 440, "MASTER", null, 120, 10, 4);

        assertThatThrownBy(() -> jdbc.update(insertar, perfil, 420, "gold", "II", 1, 1, 1))
                .isInstanceOf(DataIntegrityViolationException.class);           // tier fuera del catálogo
        assertThatThrownBy(() -> jdbc.update(insertar, perfil, 420, "GOLD", "V", 1, 1, 1))
                .isInstanceOf(DataIntegrityViolationException.class);           // división inválida
        assertThatThrownBy(() -> jdbc.update(insertar, perfil, 420, "GOLD", "I", -1, 1, 1))
                .isInstanceOf(DataIntegrityViolationException.class);           // LP negativo
        assertThatThrownBy(() -> jdbc.update(insertar, perfil, 99999, "GOLD", "I", 1, 1, 1))
                .isInstanceOf(DataIntegrityViolationException.class);           // cola inexistente
    }

    @Test
    void losPerfilesSinPartidasNuevasQuedanSinIconoNiNivel() {
        long perfil = perfil();

        assertThat(jdbc.queryForMap("SELECT icono_id, nivel_invocador FROM perfil WHERE id = ?", perfil))
                .containsEntry("icono_id", null).containsEntry("nivel_invocador", null);
        assertThatThrownBy(() -> jdbc.update("UPDATE perfil SET nivel_invocador = 0 WHERE id = ?", perfil))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void laMigracionDeRangoSeAplicaSobreUnaBaseConDatosYLosDejaIntactos() throws Exception {
        String esquema = "kan39_migracion";
        // Mismo patrón que EstiloDeJuegoIT: una conexión propia, que al final se desaloja del pool.
        java.sql.Connection fisica = dataSource.getConnection();
        var conexion = new org.springframework.jdbc.datasource.SingleConnectionDataSource(fisica, true);
        try {
            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).target("10").load().migrate();
            JdbcTemplate datos = new JdbcTemplate(conexion);
            datos.execute("SET search_path TO " + esquema);
            datos.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) "
                    + "SELECT 'mig-' || n, 'la2', 'Mig' || n, 'LAS' FROM generate_series(0, 9) n");
            datos.update("""
                    WITH p AS (
                        INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                        VALUES ('LA2_MIG39', 'la2', 420, now(), 1800, '16.1') RETURNING id)
                    INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos, muertes,
                        asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones, barones)
                    SELECT p.id, f.id, 100, 'TOP', 1, true, 3, 2, 1, 150, 9000, 12000, 20, 3000, 1, 0, 0
                      FROM p CROSS JOIN perfil f""");

            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).target("11").load().migrate();

            datos.execute("SET search_path TO " + esquema);
            assertThat(datos.queryForObject("SELECT count(*) FROM perfil WHERE icono_id IS NULL AND nivel_invocador IS NULL",
                    Integer.class)).isEqualTo(10);
            assertThat(datos.queryForObject("SELECT count(*) FROM participante WHERE asesinatos = 3 AND cs = 150",
                    Integer.class)).isEqualTo(10);
            assertThat(datos.queryForObject("SELECT count(*) FROM tier", Integer.class)).isEqualTo(10);
            assertThat(datos.queryForObject("SELECT count(*) FROM temporada WHERE fin IS NULL", Integer.class)).isEqualTo(1);
            assertThat(datos.queryForObject("SELECT count(*) FROM rango_registro", Integer.class)).isZero();
        } finally {
            new JdbcTemplate(conexion).execute("RESET search_path");
            dataSource.unwrap(com.zaxxer.hikari.HikariDataSource.class).evictConnection(fisica);
        }
        for (int i = 0; i < 12; i++) {
            assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo("public");
        }
    }

    @Test
    void laMigracionDeItemsSeAplicaSobreUnaBaseConDatosYLasPartidasViejasQuedanConNulos() throws Exception {
        String esquema = "kan45_migracion";
        java.sql.Connection fisica = dataSource.getConnection();
        var conexion = new org.springframework.jdbc.datasource.SingleConnectionDataSource(fisica, true);
        try {
            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).target("11").load().migrate();
            JdbcTemplate datos = new JdbcTemplate(conexion);
            datos.execute("SET search_path TO " + esquema);
            datos.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) "
                    + "SELECT 'mig-' || n, 'la2', 'Mig' || n, 'LAS' FROM generate_series(0, 9) n");
            datos.update("""
                    WITH p AS (
                        INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                        VALUES ('LA2_MIG45', 'la2', 420, now(), 1800, '16.1') RETURNING id)
                    INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos, muertes,
                        asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones, barones)
                    SELECT p.id, f.id, 100, 'TOP', 1, true, 3, 2, 1, 150, 9000, 12000, 20, 3000, 1, 0, 0
                      FROM p CROSS JOIN perfil f""");

            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).target("12").load().migrate();

            datos.execute("SET search_path TO " + esquema);
            assertThat(datos.queryForObject("""
                    SELECT count(*) FROM participante WHERE asesinatos = 3 AND cs = 150 AND hechizo1 IS NULL
                       AND hechizo2 IS NULL AND runa_principal IS NULL AND estilo_secundario IS NULL
                       AND nivel_campeon IS NULL""", Integer.class)).isEqualTo(10);
            assertThat(datos.queryForObject("SELECT count(*) FROM participante_item", Integer.class)).isZero();
            assertThat(datos.queryForObject("SELECT count(*) FROM equipo_partida", Integer.class)).isZero();
        } finally {
            new JdbcTemplate(conexion).execute("RESET search_path");
            dataSource.unwrap(com.zaxxer.hikari.HikariDataSource.class).evictConnection(fisica);
        }
        for (int i = 0; i < 12; i++) {
            assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo("public");
        }
    }

    @Test
    void laMigracionDeBuildSeAplicaSobreUnaBaseConDatosYSusRestriccionesSeCumplen() throws Exception {
        String esquema = "kan69_migracion";
        java.sql.Connection fisica = dataSource.getConnection();
        var conexion = new org.springframework.jdbc.datasource.SingleConnectionDataSource(fisica, true);
        try {
            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).target("15").load().migrate();
            JdbcTemplate datos = new JdbcTemplate(conexion);
            datos.execute("SET search_path TO " + esquema);
            datos.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) "
                    + "SELECT 'mig-' || n, 'la2', 'Mig' || n, 'LAS' FROM generate_series(0, 9) n");
            datos.update("""
                    WITH p AS (
                        INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                        VALUES ('LA2_MIG69', 'la2', 420, now(), 1800, '16.1') RETURNING id)
                    INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos, muertes,
                        asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones, barones)
                    SELECT p.id, f.id, 100, 'TOP', 1, true, 3, 2, 1, 150, 9000, 12000, 20, 3000, 1, 0, 0
                      FROM p CROSS JOIN perfil f""");

            Flyway.configure().configuration(flyway.getConfiguration()).dataSource(conexion)
                    .schemas(esquema).defaultSchema(esquema).target("17").load().migrate();

            datos.execute("SET search_path TO " + esquema);
            assertThat(datos.queryForObject("SELECT count(*) FROM participante WHERE asesinatos = 3 AND cs = 150",
                    Integer.class)).isEqualTo(10);
            assertThat(datos.queryForObject("SELECT count(*) FROM partida WHERE build_revisada_en IS NULL", Integer.class))
                    .isEqualTo(1);
            assertThat(datos.queryForObject("SELECT count(*) FROM participante_build", Integer.class)).isZero();

            long id = datos.queryForObject("SELECT min(id) FROM participante", Long.class);
            String eventos = "evento_segundos, evento_items, evento_ventas) VALUES (?, ";
            for (String mala : new String[] {"runas_principales) VALUES (?, '{}'", "runas_principales) VALUES (?, '{1,NULL}'",
                    "runas_secundarias) VALUES (?, '{1,2,3,4,5,6,7}'", "fragmentos) VALUES (?, '{5001,5002}'",
                    "habilidades) VALUES (?, '{1,5}'", "habilidades) VALUES (?, array_fill(1, ARRAY[31])::smallint[]",
                    "evento_segundos) VALUES (?, '{1}'", eventos + "'{1,2}', '{1055}', '{f}'",
                    eventos + "'{-1}', '{1055}', '{f}'", eventos + "'{1}', '{0}', '{f}'",
                    eventos + "array_fill(1, ARRAY[301]), array_fill(1, ARRAY[301]), array_fill(false, ARRAY[301])"}) {
                assertThatThrownBy(() -> datos.update("INSERT INTO participante_build (participante_id, " + mala + ")", id))
                        .as(mala).isInstanceOf(DataIntegrityViolationException.class);
            }
            assertThat(datos.update("INSERT INTO participante_build (participante_id, habilidades, evento_segundos, "
                    + "evento_items, evento_ventas) VALUES (?, '{}', '{}', '{}', '{}')", id)).isEqualTo(1);
        } finally {
            new JdbcTemplate(conexion).execute("RESET search_path");
            // V3, al migrar el otro esquema, vuelve a dar permisos sobre todo public: se quita el del historial.
            jdbc.execute("REVOKE ALL ON TABLE public.flyway_schema_history FROM genlol_test_app");
            dataSource.unwrap(com.zaxxer.hikari.HikariDataSource.class).evictConnection(fisica);
        }
        for (int i = 0; i < 12; i++) {
            assertThat(jdbc.queryForObject("SELECT current_schema()", String.class)).isEqualTo("public");
        }
    }
}
