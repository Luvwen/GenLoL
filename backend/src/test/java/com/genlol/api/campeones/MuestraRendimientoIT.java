package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.riot.Plataforma;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * La muestra en su tope (20.000 Partidas) más 3.000 guardadas con build y rango: el cálculo completo (conteo y
 * lectura de filas) entra en los 2 s y se mide el tamaño por Partida (ADR 0008). Cada Participante de la muestra
 * lleva 18 habilidades y 35 eventos de compra, como una Partida larga; las guardadas, también.
 */
@Testcontainers(disabledWithoutDocker = true)
class MuestraRendimientoIT {

    private static final Logger log = LoggerFactory.getLogger(MuestraRendimientoIT.class);
    private static final int PARTIDAS = 20_000;
    private static final int GUARDADAS = 3_000;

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
            jdbc.update("INSERT INTO muestra_partida (riot_id, region_codigo, dia, parche, baneos) "
                    + "SELECT 'LA2_' || (1500000000 + n), (ARRAY['la1','la2','na1','br1'])[n % 4 + 1], "
                    + "DATE '2026-12-01' + n % 20, '16.24', "
                    + "(SELECT array_agg(1 + (n + b * 17) % 170) FROM generate_series(1, 10) b) FROM generate_series(1, ?) n", PARTIDAS);
            // El campeón 1 está en la mitad de las Partidas: el caso más pesado de la lectura.
            jdbc.update("""
                    INSERT INTO muestra_participante
                    SELECT m.id, CASE WHEN i = 0 AND (m.id / 4) % 2 = 0 THEN 1 ELSE 2 + (m.id + i * 17) % 170 END,
                           (ARRAY['TOP','JUNGLE','MIDDLE','BOTTOM','UTILITY'])[i % 5 + 1], i < 5,
                           CASE WHEN i < 6 THEN 'MASTER' END, 4, 7 + (m.id % 3)::int * 7, 8000, 8400,
                           ARRAY[8001 + (m.id % 40)::int, 9111, 9104, 8014], ARRAY[8473, 8242 + (m.id % 7)::int],
                           '{5008,5010,5001}',
                           CASE WHEN m.id % 3 = 0 THEN '{3,1,2,3,3,4,3,1,3,1,4,1,1,2,2,4,2,2}'::smallint[]
                                ELSE '{1,2,3,1,1,4,1,2,1,2,4,2,2,3,3,4,3,3}'::smallint[] END,
                           (SELECT array_agg(g * 50) FROM generate_series(1, 35) g),
                           (SELECT array_agg(1000 + ((g + m.id % 7) % 35 + 1) * 13 ORDER BY g)
                              FROM generate_series(1, 35) g),
                           (SELECT array_agg(g % 9 = 0) FROM generate_series(1, 35) g)
                      FROM muestra_partida m CROSS JOIN generate_series(0, 9) i""");
            jdbc.execute("VACUUM ANALYZE");
            long bytes = jdbc.queryForObject("SELECT pg_total_relation_size('muestra_partida') "
                    + "+ pg_total_relation_size('muestra_participante')", Long.class);
            long base = jdbc.queryForObject("SELECT pg_database_size(current_database())", Long.class);
            var tm = new DataSourceTransactionManager(datos);
            sembrarGuardadas(jdbc, new TransactionTemplate(tm));
            jdbc.execute("VACUUM ANALYZE");
            var repositorio = new CampeonesRepositorio(jdbc, tm);
            Duration peorUniverso = Duration.ZERO;
            for (Tier tier : new Tier[] {null, Tier.MASTER}) {
                for (Plataforma region : new Plataforma[] {null, Plataforma.LA2}) {
                    long inicio = System.nanoTime();
                    Universo universo = repositorio.universo(tier, region);
                    Categoria categoria = Categoria.de(1, com.genlol.api.modelo.Rol.TOP, universo);
                    Duration duracion = Duration.ofNanos(System.nanoTime() - inicio);
                    assertThat(universo.elegido(1, com.genlol.api.modelo.Rol.TOP)).isPositive();
                    assertThat(categoria.puntaje()).isNotNull();
                    assertThat(universo.baneados().isEmpty()).isEqualTo(tier != null);
                    log.info("Universo con la muestra llena: tier={} región={} base={} cálculo={} ms", tier, region,
                            universo.base(), duracion.toMillis());
                    peorUniverso = duracion.compareTo(peorUniverso) > 0 ? duracion : peorUniverso;
                }
            }
            assertThat(peorUniverso).isLessThan(Duration.ofSeconds(2));
            var servicio = new EstadisticasService(repositorio,
                    new CacheCampeonesProperties(10, Duration.ofMinutes(10)), () -> Optional.of(catalogo()),
                    Clock.systemUTC());
            Duration peor = Duration.ZERO;
            for (var filtro : new Object[][] {{null, null}, {null, Plataforma.LA2}, {Tier.MASTER, null},
                    {Tier.MASTER, Plataforma.LA2}}) {
                long inicio = System.nanoTime();
                var resultado = servicio.estadisticas(
                        new Filtros(1, null, (Tier) filtro[0], (Plataforma) filtro[1]));
                Duration duracion = Duration.ofNanos(System.nanoTime() - inicio);
                assertThat(resultado.runas().partidasConDato()).isPositive();
                assertThat(resultado.hechizos().partidasConDato()).isEqualTo(resultado.partidas());
                assertThat(resultado.habilidades().partidasConDato()).isEqualTo(resultado.partidas());
                assertThat(resultado.items().iniciales().partidasConDato()).isEqualTo(resultado.partidas());
                assertThat(resultado.items().cores().partidasConDato()).isEqualTo(resultado.partidas());
                assertThat(resultado.items().caminos()).hasSizeBetween(3, 9)
                        .anySatisfy(c -> assertThat(c.componentes()).isNotEmpty())
                        .allSatisfy(c -> assertThat(c.partidasConDato()).isPositive());
                assertThat(resultado.items().opciones()).allSatisfy(o -> assertThat(o.items()).hasSize(3));
                assertThat(resultado.partidas()).isGreaterThan(resultado.partidasMuestra());
                log.info("Muestra llena: tier={} región={} filas={} cálculo={} ms", filtro[0], filtro[1],
                        resultado.partidas(), duracion.toMillis());
                peor = duracion.compareTo(peor) > 0 ? duracion : peor;
            }
            log.info("Muestra llena: {} bytes por partida, muestra {} MB, base vacía {} MB, base llena {} MB",
                    bytes / PARTIDAS, bytes / 1_048_576, vacia / 1_048_576, base / 1_048_576);
            assertThat(peor).isLessThan(Duration.ofSeconds(2));
            assertThat(base).isLessThan(350L * 1_048_576);
        }
    }

    /**
     * Reconoce como completos la mitad de los ids sembrados (1000 + g * 13), cada uno con una receta del largo máximo
     * que pide todos los otros.
     */
    private static CatalogoItems catalogo() {
        Set<Integer> completos = IntStream.rangeClosed(1, 35).filter(g -> g % 2 == 0).map(g -> 1000 + g * 13)
                .boxed().collect(Collectors.toSet());
        List<Integer> componentes = IntStream.range(0, Receta.MAXIMO_COMPONENTES)
                .map(i -> 1000 + (i % 18 * 2 + 1) * 13).boxed().toList();
        return new CatalogoItems(completos, completos.stream().collect(Collectors.toMap(id -> id,
                id -> Receta.de(id, Map.of(id, componentes)))));
    }

    /** Partidas guardadas con el campeón 1 en TOP (su Rol en la muestra), con build; los 5.000 Perfiles tienen rango MASTER. */
    private static void sembrarGuardadas(JdbcTemplate jdbc, TransactionTemplate tx) {
        jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) "
                + "SELECT 'rend-' || n, 'la2', 'n' || n, 't' FROM generate_series(1, 5000) n");
        jdbc.update("INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas, "
                + "registrado_en) SELECT p.id, 420, 'MASTER', 'I', 0, 0, 0, now() - make_interval(days => d) "
                + "FROM perfil p CROSS JOIN generate_series(1, 3) d");
        // En una transacción: el trigger diferido exige los 10 Participantes al confirmar.
        tx.executeWithoutResult(estado -> {
            jdbc.update("INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, "
                    + "version_juego) SELECT 'REND_' || n, (ARRAY['la1','la2','na1','br1'])[n % 4 + 1], 420, "
                    + "TIMESTAMPTZ '2026-12-01 12:00Z', 1800, '16.24' FROM generate_series(1, ?) n", GUARDADAS);
            jdbc.update("""
                    INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos,
                        muertes, asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones,
                        barones, hechizo1, hechizo2, estilo_secundario)
                    SELECT pa.id, (SELECT min(id) FROM perfil) + (pa.id * 10 + i) % 5000, 100 + 100 * (i / 5),
                           (ARRAY['TOP','JUNGLE','MIDDLE','BOTTOM','UTILITY'])[i % 5 + 1],
                           CASE WHEN i = 0 THEN 1 ELSE 2 + i END, i < 5, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 4, 14, 8400
                      FROM partida pa CROSS JOIN generate_series(0, 9) i""");
        });
        jdbc.update("""
                INSERT INTO participante_build (participante_id, estilo_principal, runas_principales, runas_secundarias,
                    fragmentos, habilidades, evento_segundos, evento_items, evento_ventas)
                SELECT id, 8000, ARRAY[8001 + (partida_id % 40)::int, 9111, 9104, 8014], '{8473,8242}',
                       '{5008,5010,5001}', '{1,2,3,1,1,4,1,2,1,2,4,2,2,3,3,4,3,3}',
                       (SELECT array_agg(g * 50) FROM generate_series(1, 35) g),
                       (SELECT array_agg(1000 + ((g + partida_id % 7) % 35 + 1) * 13 ORDER BY g)
                          FROM generate_series(1, 35) g),
                       (SELECT array_agg(g % 9 = 0) FROM generate_series(1, 35) g)
                  FROM participante""");
    }
}
