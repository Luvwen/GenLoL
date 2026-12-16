package com.genlol.api.ingesta;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.benchmark.Benchmark;
import com.genlol.api.benchmark.BenchmarkService;
import com.genlol.api.benchmark.Tier;
import com.genlol.api.evaluacion.Metrica;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Los benchmarks se acumulan al guardar cada Partida y no cuentan dos veces (KAN-81). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class BenchmarkAlImportarIT {

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void riotFalso(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
    }

    @Autowired
    ImportacionService importacion;

    @Autowired
    BenchmarkService benchmarks;

    @Autowired
    JdbcTemplate jdbc;

    private long cantidadRol(String rol, String metrica) {
        return jdbc.queryForList("SELECT cantidad FROM benchmark_rol WHERE rol_codigo = ? AND metrica_codigo = ?",
                Long.class, rol, metrica).stream().findFirst().orElse(0L);
    }

    private void importar(String nombre, String puuid, String partidaId, String json) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson("[\"" + partidaId + "\"]")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + partidaId)).willReturn(okJson(json)));
        importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2);
    }

    @Test
    void alImportarUnaPartidaSumaPorTierYRolYReimportarNoDuplica() {
        // El Perfil buscado ya tiene rango GOLD en la cola de la Partida, de antes de que empiece.
        jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES ('puuid-bm1', 'la2', 'Bench', 'LAS')");
        jdbc.update("""
                INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas, registrado_en)
                SELECT id, 420, 'GOLD', 'II', 50, 10, 10, '2025-12-01T00:00:00Z' FROM perfil WHERE puuid = 'puuid-bm1'""");
        long topAntes = cantidadRol("TOP", "KDA");
        long bottomAntes = cantidadRol("BOTTOM", "KDA");

        // Jugador 3 (BOTTOM) abandona; los demás cuentan.
        importar("Bench", "puuid-bm1", "LA2_81001", PartidasDePrueba.jsonVariado("LA2_81001", "puuid-bm1", 420, 3));

        assertThat(cantidadRol("TOP", "KDA") - topAntes).isEqualTo(2);
        assertThat(cantidadRol("BOTTOM", "KDA") - bottomAntes).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM benchmark_partida b JOIN partida p ON p.id = b.partida_id "
                + "WHERE p.riot_id = 'LA2_81001'", Integer.class)).isEqualTo(1);
        // Solo el Perfil buscado tiene tier (los otros nueve no tienen rango): GOLD, TOP, una muestra.
        assertThat(jdbc.queryForObject("SELECT sum(cantidad) FROM benchmark_tier_rol WHERE tier_codigo = 'GOLD' "
                + "AND metrica_codigo = 'KDA'", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT suma FROM benchmark_tier_rol WHERE tier_codigo = 'GOLD' AND rol_codigo = 'TOP' "
                + "AND metrica_codigo = 'CS_POR_MINUTO'", Double.class)).isCloseTo(100 / 30.0, within(1e-9));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM benchmark_tier_rol WHERE tier_codigo = 'GOLD'", Integer.class))
                .isEqualTo(Metrica.values().length);

        // Reimportar y volver a acumular la misma Partida no cambia nada.
        long partidaId = jdbc.queryForObject("SELECT id FROM partida WHERE riot_id = 'LA2_81001'", Long.class);
        importacion.importarPrimeraVez(RiotId.parsear("Bench#LAS"), Plataforma.LA2);
        assertThat(benchmarks.acumular(partidaId)).isFalse();
        assertThat(cantidadRol("TOP", "KDA") - topAntes).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT sum(cantidad) FROM benchmark_tier_rol WHERE tier_codigo = 'GOLD' "
                + "AND metrica_codigo = 'KDA'", Long.class)).isEqualTo(1);
    }

    @Test
    void enLaPrimeraImportacionElPerfilBuscadoSumaConSuRangoActual() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/puuid-bm3")).willReturn(okJson("""
                [{"queueType":"RANKED_SOLO_5x5","tier":"PLATINUM","rank":"IV","leaguePoints":10,"wins":5,"losses":5}]""")));
        long antes = jdbc.queryForObject("SELECT coalesce(sum(cantidad), 0) FROM benchmark_tier_rol "
                + "WHERE tier_codigo = 'PLATINUM' AND rol_codigo = 'TOP' AND metrica_codigo = 'KDA'", Long.class);

        importar("BenchPrimera", "puuid-bm3", "LA2_81003", PartidasDePrueba.jsonVariado("LA2_81003", "puuid-bm3", 420, -1));

        assertThat(jdbc.queryForObject("SELECT coalesce(sum(cantidad), 0) FROM benchmark_tier_rol "
                + "WHERE tier_codigo = 'PLATINUM' AND rol_codigo = 'TOP' AND metrica_codigo = 'KDA'", Long.class) - antes)
                .isEqualTo(1);
    }

    @Test
    void unaPartidaDeColaNoEvaluableQuedaMarcadaSinSumar() {
        long antes = cantidadRol("MIDDLE", "KDA");
        importar("BenchAram", "puuid-bm2", "LA2_81002", PartidasDePrueba.jsonVariado("LA2_81002", "puuid-bm2", 450, -1));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM benchmark_partida b JOIN partida p ON p.id = b.partida_id "
                + "WHERE p.riot_id = 'LA2_81002'", Integer.class)).isEqualTo(1);
        assertThat(cantidadRol("MIDDLE", "KDA")).isEqualTo(antes);
    }

    @Test
    void laConsultaUsaElTierConDiezMuestrasYSinEllasElPromedioDelRol() {
        jdbc.update("""
                INSERT INTO benchmark_tier_rol (tier_codigo, rol_codigo, metrica_codigo, suma, cantidad) VALUES
                    ('CHALLENGER', 'UTILITY', 'VISION', 100, 10), ('CHALLENGER', 'TOP', 'VISION', 90, 9)
                ON CONFLICT (tier_codigo, rol_codigo, metrica_codigo) DO UPDATE SET suma = EXCLUDED.suma, cantidad = EXCLUDED.cantidad""");
        jdbc.update("""
                INSERT INTO benchmark_rol (rol_codigo, metrica_codigo, suma, cantidad) VALUES
                    ('TOP', 'VISION', 50, 5), ('TOP', 'OBJETIVOS', 50, 5)
                ON CONFLICT (rol_codigo, metrica_codigo) DO UPDATE
                   SET suma = benchmark_rol.suma + EXCLUDED.suma, cantidad = benchmark_rol.cantidad + EXCLUDED.cantidad""");
        Benchmark global = benchmarks.consultar(null, Rol.TOP, Metrica.VISION).orElseThrow();
        assertThat(global.respaldo()).isTrue();

        assertThat(benchmarks.consultar(Tier.CHALLENGER, Rol.UTILITY, Metrica.VISION))
                .contains(new Benchmark(10, 10, false));
        assertThat(benchmarks.consultar(Tier.CHALLENGER, Rol.TOP, Metrica.VISION)).contains(global);
        assertThat(benchmarks.consultar(Tier.IRON, Rol.TOP, Metrica.VISION)).contains(global);
        Optional<Benchmark> sinDatos = benchmarks.consultar(Tier.IRON, Rol.TOP, Metrica.OBJETIVOS);
        assertThat(sinDatos.map(Benchmark::respaldo)).hasValueSatisfying(r -> assertThat(r).isTrue());
    }
}
