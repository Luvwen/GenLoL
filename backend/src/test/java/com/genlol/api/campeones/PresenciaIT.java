package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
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
 * Pick rate, ban rate (KAN-114), categoría (KAN-115) y la migración V26, en una base propia: dependen de todas las
 * Partidas, así que con la compartida los números cambiarían según qué test corrió antes.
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
                () -> Optional.of(new CatalogoItems(Set.of(), Recetas.NINGUNA)), Clock.systemUTC())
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

    /** {@code partidas} de la muestra con los campeones 1 a 10 en TOP: el campeón {@code c} gana las primeras 2c. */
    private void lote(String prefijo, String region, String tier, int partidas) {
        jdbc.update("INSERT INTO muestra_partida (riot_id, region_codigo, dia) SELECT ? || n, ?, now() "
                + "FROM generate_series(1, ?) n", prefijo, region, partidas);
        jdbc.update("INSERT INTO muestra_participante (muestra_partida_id, campeon_id, rol, gano, tier_codigo) "
                + "SELECT m.id, c, 'TOP', CAST(substr(m.riot_id, ?) AS integer) <= 2 * c, ? "
                + "FROM muestra_partida m CROSS JOIN generate_series(1, 10) c WHERE m.riot_id LIKE ? || '%'",
                prefijo.length() + 1, tier, prefijo);
    }

    @Test
    void laCategoriaComparaSoloLaMismaPosicionConLasDosFuentesSinRepetidasNiRemakes() {
        migrar("26");
        lote("T", "la2", null, 20);
        assertThat(leer(10, null, null, null).categoria()).isEqualTo(
                new Categoria(Categoria.Letra.S, new BigDecimal("81.3"), 10, false, null));     // 62,5 + 18,75
        assertThat(leer(5, null, null, null).categoria()).isEqualTo(
                new Categoria(Categoria.Letra.B, new BigDecimal("46.5"), 10, false, null));     // 27,78 + 18,75
        assertThat(leer(10, Rol.JUNGLE, null, null).categoria().motivo())
                .isEqualTo(Categoria.Motivo.MUESTRA_INSUFICIENTE);

        // MIDDLE: 18 de la muestra y 1 guardada; ni la repetida ni el Remake llegan a 20.
        for (int i = 0; i < 18; i++) {
            muestreada("M" + i, "la2", 7, null);
        }
        guardada("G1", "la2", 420, false, 7, null);
        muestreada("G1", "la2", 7, null);
        guardada("REMAKE", "la2", 420, true, 7, null);
        assertThat(leer(7, Rol.MIDDLE, null, null).categoria())
                .isEqualTo(new Categoria(null, null, 0, false, Categoria.Motivo.MUESTRA_INSUFICIENTE));
        guardada("G2", "la2", 420, false, 7, null);
        assertThat(leer(7, Rol.MIDDLE, null, null).categoria())
                .isEqualTo(new Categoria(null, null, 1, false, Categoria.Motivo.POCOS_COMPARABLES));
        // Los nueve de relleno de esas Partidas llegan justo a 20 en TOP y se suman a los diez del lote.
        assertThat(leer(10, Rol.TOP, null, null).categoria().campeonesComparados()).isEqualTo(19);
    }

    @Test
    void losFiltrosDefinenLosComparablesYElUmbralDeBaneos() {
        migrar("26");
        lote("A", "la2", "MASTER", 100);
        lote("B", "br1", "GRANDMASTER", 19);
        jdbc.update("UPDATE muestra_partida SET baneos = '{10}' WHERE region_codigo = 'la2'");

        Categoria deLas = leer(10, null, null, Plataforma.LA2).categoria();
        assertThat(deLas.usaBanRate()).isTrue();
        assertThat(deLas.puntaje()).isEqualByComparingTo("85");              // 50 + 15 + 20
        assertThat(leer(10, null, null, Plataforma.BR1).categoria())
                .isEqualTo(new Categoria(null, null, 0, false, Categoria.Motivo.MUESTRA_INSUFICIENTE));
        assertThat(leer(10, null, Tier.MASTER, null).categoria())
                .isEqualTo(new Categoria(Categoria.Letra.S, new BigDecimal("81.3"), 10, false, null));
        assertThat(leer(10, null, Tier.GRANDMASTER, null).categoria().motivo())
                .isEqualTo(Categoria.Motivo.MUESTRA_INSUFICIENTE);
        jdbc.update("UPDATE muestra_partida SET baneos = NULL WHERE riot_id = 'A1'");
        assertThat(leer(10, null, null, Plataforma.LA2).categoria().usaBanRate()).isFalse();
    }

    @Test
    void laCacheNoMezclaPosicionesNiFiltrosYVence() {
        migrar("26");
        lote("T", "la2", "MASTER", 20);
        Instant[] ahora = {Instant.parse("2026-12-23T12:00:00Z")};
        Clock reloj = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zona) {
                return this;
            }

            @Override
            public Instant instant() {
                return ahora[0];
            }
        };
        var servicio = new EstadisticasService(new CampeonesRepositorio(jdbc, new DataSourceTransactionManager(datos)),
                new CacheCampeonesProperties(10, Duration.ofMinutes(10)),
                () -> Optional.of(new CatalogoItems(Set.of(), Recetas.NINGUNA)), reloj);
        var top = new Filtros(10, Rol.TOP, null, null);

        assertThat(servicio.estadisticas(top).categoria().campeonesComparados()).isEqualTo(10);
        assertThat(servicio.estadisticas(new Filtros(10, Rol.MIDDLE, null, null)).categoria().campeonesComparados())
                .isZero();
        assertThat(servicio.estadisticas(new Filtros(10, Rol.TOP, Tier.GOLD, null)).categoria().campeonesComparados())
                .isZero();
        jdbc.update("INSERT INTO muestra_participante (muestra_partida_id, campeon_id, rol, gano) "
                + "SELECT id, 11, 'TOP', true FROM muestra_partida");
        assertThat(servicio.estadisticas(top).categoria().campeonesComparados()).isEqualTo(10);
        ahora[0] = ahora[0].plus(Duration.ofMinutes(10));
        assertThat(servicio.estadisticas(top).categoria().campeonesComparados()).isEqualTo(11);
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
