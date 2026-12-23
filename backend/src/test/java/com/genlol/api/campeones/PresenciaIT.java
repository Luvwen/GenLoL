package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.campeones.Presencia.MotivoSinBanRate;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Pick rate y ban rate (KAN-114) y la migración V26, en una base propia: dependen de todas las Partidas, así que con
 * la compartida los números cambiarían según qué test corrió antes.
 */
@Testcontainers(disabledWithoutDocker = true)
class PresenciaIT {

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));

    private DriverManagerDataSource datos;
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;

    /** Base recién migrada hasta V25: cada test decide cuándo llega V26. */
    @BeforeEach
    void baseNueva() {
        datos = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new JdbcTemplate(datos);
        tx = new TransactionTemplate(new DataSourceTransactionManager(datos));
        jdbc.execute("DROP SCHEMA public CASCADE");
        jdbc.execute("CREATE SCHEMA public");
        migrar("25");
    }

    private void migrar(String version) {
        Flyway.configure().dataSource(datos).locations("classpath:db/migration", "classpath:db/test-callback")
                .placeholders(Map.of("app_role", "genlol_test_app")).target(version).load().migrate();
    }

    /** Sin caché previa: cada llamada lee la base. */
    private Estadisticas leer(int campeon, Rol rol, Tier tier, Plataforma region) {
        return new EstadisticasService(new CampeonesRepositorio(jdbc, new DataSourceTransactionManager(datos)),
                new CacheCampeonesProperties(10, Duration.ofMinutes(10)),
                () -> Optional.of(new CatalogoItems(Set.of())), Clock.systemUTC())
                .estadisticas(new Filtros(campeon, rol, tier, region));
    }

    private Presencia presencia(int campeon, Tier tier, Plataforma region) {
        return leer(campeon, null, tier, region).presencia();
    }

    /** Guardada con {@code campeon} en MIDDLE (con ese tier si no es nulo) y nueve de relleno sin tier. */
    private void guardada(String id, String region, int cola, boolean remake, int campeon, String tier) {
        tx.executeWithoutResult(estado -> {
            long partida = jdbc.queryForObject("INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, "
                    + "duracion_segundos, version_juego, es_remake) VALUES (?, ?, ?, now(), 1800, '16.24', ?) "
                    + "RETURNING id", Long.class, id, region, cola, remake);
            for (int i = 0; i < 10; i++) {
                long perfil = jdbc.queryForObject("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) "
                        + "VALUES (?, 'la2', 'n', 't') RETURNING id", Long.class, id + "-" + i);
                jdbc.update("INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos, "
                        + "muertes, asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, "
                        + "dragones, barones) VALUES (?, ?, 100, ?, ?, true, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0)",
                        partida, perfil, i == 0 ? "MIDDLE" : "TOP", i == 0 ? campeon : 800 + i);
                if (i == 0 && tier != null) {
                    jdbc.update("INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, "
                            + "derrotas) VALUES (?, 420, ?, 'I', 0, 0, 0)", perfil, tier);
                }
            }
        });
    }

    /** De la muestra: {@code campeon} en MIDDLE y nueve de relleno, los diez con ese tier. */
    private void muestreada(String id, String region, int campeon, String tier) {
        long partida = jdbc.queryForObject("INSERT INTO muestra_partida (riot_id, region_codigo, dia) "
                + "VALUES (?, ?, now()) RETURNING id", Long.class, id, region);
        jdbc.update("INSERT INTO muestra_participante (muestra_partida_id, campeon_id, rol, gano, tier_codigo) "
                + "SELECT ?, CASE WHEN i = 0 THEN ? ELSE 800 + i END, CASE WHEN i = 0 THEN 'MIDDLE' ELSE 'TOP' END, "
                + "true, ? FROM generate_series(0, 9) i", partida, campeon, tier);
    }

    private void baneos(String tabla, String id, String lista) {
        assertThat(jdbc.update("UPDATE " + tabla + " SET baneos = CAST(? AS integer[]) WHERE riot_id = ?", lista, id))
                .isEqualTo(1);
    }

    @Test
    void elPickRateCuentaTodasLasPartidasDeLasDosFuentesUnaSolaVez() {
        migrar("26");
        for (int i = 0; i < 40; i++) {
            if (i < 15) {
                guardada("G" + i, "la2", 420, false, i < 4 ? 7 : 50, null);
            } else {
                muestreada("M" + i, i < 35 ? "la2" : "br1", i < 21 ? 7 : 50, "MASTER");
            }
        }
        // No cuentan: la misma Partida en la muestra, otra cola y un Remake.
        muestreada("G0", "la2", 7, "MASTER");
        guardada("FLEX", "la2", 440, false, 7, null);
        guardada("REMAKE", "la2", 420, true, 7, null);

        Estadisticas todas = leer(7, null, null, null);
        assertThat(todas.partidas()).isEqualTo(10);
        assertThat(todas.presencia().pickRate()).isEqualByComparingTo("25.0");
        assertThat(todas.presencia().basePickRate()).isEqualTo(40);
        assertThat(leer(7, Rol.TOP, null, null).presencia().pickRate()).isEqualByComparingTo("0");
        assertThat(presencia(50, null, Plataforma.BR1).pickRate()).isEqualByComparingTo("100");
        assertThat(presencia(7, null, Plataforma.BR1).pickRate()).isEqualByComparingTo("0");
        assertThat(presencia(7, null, Plataforma.BR1).basePickRate()).isEqualTo(5);
        assertThat(presencia(7, null, Plataforma.KR).pickRate()).isNull();
    }

    @Test
    void conTierElPickRateEsPorParticipacionesYElBanRateNoSeInforma() {
        migrar("26");
        muestreada("M1", "la2", 7, "MASTER");
        muestreada("M2", "la2", 50, "MASTER");
        muestreada("M3", "la2", 50, "MASTER");
        muestreada("M4", "br1", 7, "GRANDMASTER");
        guardada("G1", "la2", 420, false, 7, "MASTER");
        guardada("G2", "la2", 420, false, 7, "GOLD");
        baneos("partida", "G1", "{7}");

        Presencia master = presencia(7, Tier.MASTER, null);
        assertThat(master.basePickRate()).isEqualTo(31);                     // 30 de la muestra y 1 guardada
        assertThat(master.pickRate()).isEqualByComparingTo("64.5");          // 2 / (31 / 10)
        assertThat(master.banRate()).isNull();
        assertThat(master.partidasConDatoDeBaneos()).isNull();
        assertThat(master.motivoSinBanRate()).isEqualTo(MotivoSinBanRate.FILTRO_DE_RANGO);
        assertThat(presencia(7, Tier.MASTER, Plataforma.BR1).basePickRate()).isZero();
        assertThat(presencia(7, Tier.MASTER, Plataforma.BR1).pickRate()).isNull();
        assertThat(presencia(7, Tier.GOLD, null).pickRate()).isEqualByComparingTo("100");
    }

    @Test
    void elBanRateUsaSoloLasPartidasConDatoYLaGuardadaMandaSobreLaRepetida() {
        migrar("26");
        guardada("G1", "la2", 420, false, 50, null);
        guardada("G2", "la2", 420, false, 50, null);
        guardada("G3", "la2", 420, false, 50, null);                         // sin dato
        guardada("REMAKE", "la2", 420, true, 50, null);
        guardada("FLEX", "la2", 440, false, 50, null);
        muestreada("M1", "br1", 50, null);
        muestreada("G3", "la2", 50, null);                                   // repetida: su dato no se usa
        baneos("partida", "G1", "{7,9}");
        baneos("partida", "G2", "{}");
        baneos("partida", "REMAKE", "{7}");
        baneos("partida", "FLEX", "{7}");
        baneos("muestra_partida", "M1", "{7}");
        baneos("muestra_partida", "G3", "{7}");

        Presencia siete = presencia(7, null, null);                          // nunca elegido
        assertThat(siete.pickRate()).isEqualByComparingTo("0");
        assertThat(siete.banRate()).isEqualByComparingTo("66.7");
        assertThat(siete.partidasConBaneo()).isEqualTo(2);
        assertThat(siete.partidasConDatoDeBaneos()).isEqualTo(3);
        assertThat(siete.motivoSinBanRate()).isNull();
        assertThat(leer(7, Rol.TOP, null, null).presencia().banRate()).isEqualByComparingTo("66.7");
        assertThat(presencia(7, null, Plataforma.LA2).banRate()).isEqualByComparingTo("50");
        assertThat(presencia(50, null, null).banRate()).isEqualByComparingTo("0");
    }

    @Test
    void v26DejaIgualLasFilasYSinDatoLasPartidasViejasYSuReversionSoloSacaLosBaneos() throws Exception {
        guardada("G1", "la2", 420, false, 7, null);
        muestreada("M1", "la2", 7, null);
        List<String> antes = filas();

        migrar("26");

        assertThat(jdbc.queryForObject("SELECT (SELECT count(*) FROM partida WHERE baneos IS NULL) "
                + "+ (SELECT count(*) FROM muestra_partida WHERE baneos IS NULL)", Integer.class)).isEqualTo(2);
        Presencia vieja = presencia(7, null, null);
        assertThat(vieja.pickRate()).isEqualByComparingTo("100");
        assertThat(vieja.banRate()).isNull();
        assertThat(vieja.partidasConDatoDeBaneos()).isZero();
        assertThat(vieja.motivoSinBanRate()).isEqualTo(MotivoSinBanRate.SIN_DATOS);
        for (String tabla : List.of("partida", "muestra_partida")) {
            for (String mala : List.of("{0}", "{-1}", "{1000000}", "{1,NULL}")) {
                assertThatThrownBy(() -> jdbc.update("UPDATE " + tabla + " SET baneos = CAST(? AS integer[])", mala))
                        .as(tabla + mala).isInstanceOf(DataIntegrityViolationException.class);
            }
        }

        try (Connection conexion = datos.getConnection()) {
            ScriptUtils.executeSqlScript(conexion, new EncodedResource(
                    new ClassPathResource("db/rollback/revert_V26__baneos_partida.sql"), StandardCharsets.UTF_8));
        }
        assertThat(filas()).isEqualTo(antes);
    }

    /** Todo el contenido de las cuatro tablas, columnas incluidas. */
    private List<String> filas() {
        return List.of("partida", "participante", "muestra_partida", "muestra_participante").stream()
                .flatMap(t -> jdbc.queryForList("SELECT to_jsonb(t)::text FROM " + t + " t ORDER BY 1", String.class)
                        .stream()).toList();
    }
}
