package com.genlol.api.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.genlol.api.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** El leaderboard Apex (KAN-91) de punta a punta con datos sembrados: sin llamadas a Riot. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LeaderboardIT {

    private static final int SOLO = 420;
    private static final int FLEX = 440;

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void limpiar() {
        jdbc.update("UPDATE apex_estado SET snapshot_publicado_id = NULL, actualizado_en = NULL, "
                + "refresco_tomado_en = NULL, fallas_consecutivas = 0, enriquecimiento_tomado_en = NULL, "
                + "proximo_intento_en = ?", Timestamp.from(Instant.now().plusSeconds(3600)));   // sin refresco a Riot
        jdbc.update("DELETE FROM apex_snapshot");
        jdbc.update("DELETE FROM apex_resumen");
        jdbc.update("DELETE FROM apex_jugador");
    }

    /** Un jugador a sembrar: PUUID, tier, LP, victorias y derrotas. */
    private record Fila(String puuid, String tier, int lp, int v, int d) {
    }

    /** Publica un snapshot sin pasar por Riot; el lease de enriquecimiento tomado evita llamadas también ahí. */
    private void sembrar(String region, int cola, Instant actualizado, List<Fila> filas) {
        long id = jdbc.queryForObject("INSERT INTO apex_snapshot (region_codigo, cola_id, creado_en, total_entradas) "
                + "VALUES (?, ?, ?, ?) RETURNING id", Long.class, region, cola, Timestamp.from(actualizado), filas.size());
        for (Fila f : filas) {
            jdbc.update("INSERT INTO apex_entrada (snapshot_id, puuid, tier_codigo, liga_puntos, division, victorias, "
                    + "derrotas, veterano, inactivo, nuevo, racha) VALUES (?, ?, ?, ?, 'I', ?, ?, false, false, false, false)",
                    id, f.puuid(), f.tier(), f.lp(), f.v(), f.d());
        }
        jdbc.update("UPDATE apex_estado SET snapshot_publicado_id = ?, actualizado_en = ?, enriquecimiento_tomado_en = ? "
                + "WHERE region_codigo = ? AND cola_id = ?", id, Timestamp.from(actualizado),
                Timestamp.from(Instant.now()), region, cola);
    }

    private HttpResponse<String> pedir(String consulta) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/leaderboard" + consulta)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode leer(String consulta) throws Exception {
        var respuesta = pedir(consulta);
        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
        assertThat(respuesta.body()).doesNotContain("puuid");
        return json.readTree(respuesta.body());
    }

    private static List<String> nombres(JsonNode pagina) {
        List<String> nombres = new ArrayList<>();
        pagina.get("jugadores").forEach(j -> nombres.add(j.get("nombreJuego").asString()));
        return nombres;
    }

    private void nombrar(String puuid, String nombre) {
        jdbc.update("INSERT INTO apex_jugador (puuid, nombre_juego, etiqueta, icono_id, consultado_en) "
                + "VALUES (?, ?, 'LAS', 7, now())", puuid, nombre);
    }

    @Test
    void ordenaPorLaColaPedidaConLaOtraNulaCuandoFalta() throws Exception {
        Instant ahora = Instant.now();
        sembrar("la2", SOLO, ahora, List.of(new Fila("pA", "CHALLENGER", 100, 30, 10),
                new Fila("pB", "GRANDMASTER", 500, 20, 20), new Fila("pD", "MASTER", 300, 5, 5),
                new Fila("pC", "MASTER", 300, 0, 0)));
        sembrar("la2", FLEX, ahora, List.of(new Fila("pC", "CHALLENGER", 200, 3, 1), new Fila("pB", "MASTER", 50, 1, 3)));
        for (String p : List.of("pA", "pB", "pC", "pD")) {
            nombrar(p, "Jug" + p);
        }

        JsonNode solo = leer("?cola=solo&region=la2");
        assertThat(nombres(solo)).containsExactly("JugpA", "JugpB", "JugpC", "JugpD");    // empate de LP: por PUUID
        assertThat(solo.get("total").asInt()).isEqualTo(4);
        assertThat(solo.get("cola").asString()).isEqualTo("solo");
        assertThat(solo.get("tamano").asInt()).isEqualTo(100);
        assertThat(solo.get("jugadores").get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(solo.get("jugadores").get(0).get("tier").asString()).isEqualTo("CHALLENGER");
        assertThat(solo.get("jugadores").get(0).get("flex").isNull()).isTrue();         // pA no está en Flex
        assertThat(solo.get("jugadores").get(0).get("iconoId").asInt()).isEqualTo(7);
        assertThat(solo.get("jugadores").get(1).get("flex").get("tier").asString()).isEqualTo("MASTER");
        assertThat(solo.get("jugadores").get(2).get("solo").get("winrate").asInt()).isZero();   // 0 partidas
        assertThat(solo.get("jugadores").get(1).get("solo").get("winrate").asInt()).isEqualTo(50);

        JsonNode flex = leer("?cola=FLEX&region=la2");
        assertThat(nombres(flex)).containsExactly("JugpC", "JugpB");
        assertThat(flex.get("jugadores").get(0).get("ligaPuntos").asInt()).isEqualTo(200);
        assertThat(flex.get("jugadores").get(0).get("solo").get("tier").asString()).isEqualTo("MASTER");
        assertThat(flex.get("jugadores").get(1).get("rank").asInt()).isEqualTo(2);
    }

    @Test
    void filtraPorRegionOMezclaLasCuatroPorTierYLp() throws Exception {
        Instant ahora = Instant.now();
        sembrar("la2", SOLO, ahora.minusSeconds(60), List.of(new Fila("pX", "MASTER", 100, 1, 1)));
        sembrar("la1", SOLO, ahora.minusSeconds(600), List.of(new Fila("pZ", "MASTER", 100, 1, 1)));
        sembrar("na1", SOLO, ahora, List.of(new Fila("pY", "GRANDMASTER", 10, 1, 1)));
        nombrar("pX", "X");
        nombrar("pY", "Y");
        nombrar("pZ", "Z");

        JsonNode todas = leer("");
        assertThat(nombres(todas)).containsExactly("Y", "Z", "X");       // tier, luego LP y, en empate, región
        assertThat(todas.get("region").isNull()).isTrue();
        assertThat(Instant.parse(todas.get("actualizadoEn").asString()))
                .isCloseTo(ahora.minusSeconds(600), org.assertj.core.api.Assertions.within(java.time.Duration.ofSeconds(1)));
        assertThat(todas.get("jugadores").get(1).get("region").asString()).isEqualTo("la1");

        JsonNode soloLa2 = leer("?region=LA2");
        assertThat(nombres(soloLa2)).containsExactly("X");
        assertThat(soloLa2.get("region").asString()).isEqualTo("la2");
        assertThat(soloLa2.get("total").asInt()).isEqualTo(1);
    }

    @Test
    void laSegundaPaginaContinuaElRankYMasAllaDelTotalEsVacia() throws Exception {
        List<Fila> filas = new ArrayList<>();
        for (int i = 0; i < 130; i++) {
            filas.add(new Fila(String.format("p%03d", i), "MASTER", 1000 - i, 10, 10));
        }
        sembrar("la2", SOLO, Instant.now(), filas);

        JsonNode primera = leer("?region=la2");
        assertThat(primera.get("jugadores")).hasSize(100);
        assertThat(primera.get("total").asInt()).isEqualTo(130);
        assertThat(primera.get("totalPaginas").asInt()).isEqualTo(2);

        JsonNode segunda = leer("?region=la2&pagina=1");
        assertThat(segunda.get("jugadores")).hasSize(30);
        assertThat(segunda.get("pagina").asInt()).isEqualTo(1);
        assertThat(segunda.get("jugadores").get(0).get("rank").asInt()).isEqualTo(101);
        assertThat(segunda.get("jugadores").get(29).get("rank").asInt()).isEqualTo(130);
        assertThat(segunda.get("jugadores").get(0).get("ligaPuntos").asInt()).isEqualTo(900);

        JsonNode lejana = leer("?region=la2&pagina=5");
        assertThat(lejana.get("jugadores")).isEmpty();
        assertThat(lejana.get("total").asInt()).isEqualTo(130);
    }

    @Test
    void sinSnapshotPublicadoResponde200VacioYSinFecha() throws Exception {
        JsonNode vacio = leer("");

        assertThat(vacio.get("total").asInt()).isZero();
        assertThat(vacio.get("totalPaginas").asInt()).isZero();
        assertThat(vacio.get("jugadores")).isEmpty();
        assertThat(vacio.get("actualizadoEn").isNull()).isTrue();
    }

    @Test
    void losParametrosFueraDeLaListaDan400ConCodigoYSinEcoDelValor() throws Exception {
        for (String consulta : List.of("?cola=ranked", "?region=euw1", "?region=kr", "?pagina=-1", "?pagina=1000",
                "?pagina=abc", "?cola=solo%27%3B--")) {
            var respuesta = pedir(consulta);
            assertThat(respuesta.statusCode()).as(consulta).isEqualTo(400);
            assertThat(respuesta.body()).contains("\"codigo\":\"PARAMETRO_INVALIDO\"");
            assertThat(respuesta.body()).doesNotContain("ranked").doesNotContain("euw1").doesNotContain("abc");
        }
        assertThat(pedir("?pagina=999").statusCode()).isEqualTo(200);
    }

    @Test
    void devuelveLosRolesYCampeonesDelResumenYVaciosSiNoHayOEsInsuficiente() throws Exception {
        sembrar("la2", SOLO, Instant.now(), List.of(new Fila("pA", "CHALLENGER", 900, 1, 1),
                new Fila("pB", "GRANDMASTER", 500, 1, 1), new Fila("pC", "MASTER", 100, 1, 1)));
        for (String p : List.of("pA", "pB", "pC")) {
            nombrar(p, "Jug" + p);
        }
        jdbc.update("INSERT INTO apex_resumen (puuid, roles, campeones, partidas_analizadas, calculado_en) "
                + "VALUES ('pA', ARRAY['MIDDLE','TOP'], ARRAY[157,238,7], 10, now())");
        jdbc.update("INSERT INTO apex_resumen (puuid, partidas_analizadas, calculado_en) VALUES ('pB', 3, now())");

        JsonNode jugadores = leer("?cola=solo&region=la2").get("jugadores");

        assertThat(jugadores.get(0).get("roles").toString()).isEqualTo("[\"MIDDLE\",\"TOP\"]");
        assertThat(jugadores.get(0).get("campeones").toString()).isEqualTo("[\"157\",\"238\",\"7\"]");
        assertThat(jugadores.get(1).get("roles").size()).isZero();
        assertThat(jugadores.get(1).get("campeones").size()).isZero();
        assertThat(jugadores.get(2).get("roles").size()).isZero();
        assertThat(jugadores.get(2).get("campeones").size()).isZero();
    }

    private void resumir(String puuid, String roles, String campeones) {
        jdbc.update("INSERT INTO apex_resumen (puuid, roles, campeones, partidas_analizadas, calculado_en) "
                + "VALUES (?, " + roles + ", " + campeones + ", 10, now())", puuid);
    }

    /** pA y pC con resumen completo, pB solo TOP, pD sin fila de resumen y pE con resumen vacío (insuficiente). */
    private void sembrarFiltrables() {
        sembrar("la2", SOLO, Instant.now(), List.of(new Fila("pA", "CHALLENGER", 900, 1, 1),
                new Fila("pB", "GRANDMASTER", 500, 1, 1), new Fila("pC", "MASTER", 500, 1, 1),
                new Fila("pD", "MASTER", 400, 1, 1), new Fila("pE", "MASTER", 300, 1, 1)));
        for (String p : List.of("pA", "pB", "pC", "pD", "pE")) {
            nombrar(p, "Jug" + p);
        }
        resumir("pA", "ARRAY['MIDDLE','TOP']", "ARRAY[157,238,7]");
        resumir("pB", "ARRAY['TOP']", "ARRAY[86]");
        resumir("pC", "ARRAY['JUNGLE']", "ARRAY[157,11]");
        jdbc.update("INSERT INTO apex_resumen (puuid, partidas_analizadas, calculado_en) VALUES ('pE', 3, now())");
    }

    @Test
    void filtraPorRolSinDistinguirMayusculasYDejaFueraALosSinResumen() throws Exception {
        sembrarFiltrables();

        for (String consulta : List.of("?region=la2&rol=TOP", "?region=la2&rol=top", "?region=la2&rol=Top")) {
            JsonNode top = leer(consulta);
            assertThat(nombres(top)).as(consulta).containsExactly("JugpA", "JugpB");
            assertThat(top.get("total").asInt()).isEqualTo(2);
            assertThat(top.get("jugadores").get(1).get("rank").asInt()).isEqualTo(2);
        }
        assertThat(nombres(leer("?region=la2&rol=middle"))).containsExactly("JugpA");        // segundo rol de pA
        assertThat(nombres(leer("?region=la2&rol=JUNGLE"))).containsExactly("JugpC");
        assertThat(nombres(leer("?region=la2&rol=UTILITY"))).isEmpty();

        JsonNode sin = leer("?region=la2");                  // sin filtro siguen todos, también sin resumen
        assertThat(nombres(sin)).containsExactly("JugpA", "JugpB", "JugpC", "JugpD", "JugpE");
        assertThat(sin.get("total").asInt()).isEqualTo(5);
    }

    @Test
    void filtraPorCampeonIncluidoElTercerPuesto() throws Exception {
        sembrarFiltrables();

        assertThat(nombres(leer("?region=la2&campeon=157"))).containsExactly("JugpA", "JugpC");
        assertThat(nombres(leer("?region=la2&campeon=7"))).containsExactly("JugpA");          // 3.er campeón
        assertThat(nombres(leer("?region=la2&campeon=86"))).containsExactly("JugpB");
        JsonNode ninguno = leer("?region=la2&campeon=999");
        assertThat(nombres(ninguno)).isEmpty();
        assertThat(ninguno.get("total").asInt()).isZero();
    }

    @Test
    void combinaRolYCampeonConAnd() throws Exception {
        sembrarFiltrables();

        assertThat(nombres(leer("?region=la2&rol=TOP&campeon=157"))).containsExactly("JugpA");
        assertThat(nombres(leer("?region=la2&rol=jungle&campeon=157"))).containsExactly("JugpC");
        JsonNode vacio = leer("?region=la2&rol=JUNGLE&campeon=86");
        assertThat(nombres(vacio)).isEmpty();
        assertThat(vacio.get("total").asInt()).isZero();
        assertThat(nombres(leer("?rol=TOP&campeon=157&cola=solo"))).containsExactly("JugpA");   // sin región
    }

    @Test
    void conFiltroElTotalYLasPaginasSonConsistentesYElRankContinua() throws Exception {
        List<Fila> filas = new ArrayList<>();
        for (int i = 0; i < 250; i++) {
            filas.add(new Fila(String.format("p%03d", i), "MASTER", 2000 - i, 10, 10));
        }
        sembrar("la2", SOLO, Instant.now(), filas);
        for (int i = 0; i < 250; i++) {
            String puuid = String.format("p%03d", i);
            nombrar(puuid, "J" + i);
            resumir(puuid, i % 5 == 0 ? "ARRAY['BOTTOM']" : "ARRAY['TOP']", "ARRAY[" + (i % 5 == 0 ? 22 : 157) + "]");
        }

        JsonNode primera = leer("?region=la2&rol=top");
        JsonNode segunda = leer("?region=la2&rol=top&pagina=1");
        JsonNode tercera = leer("?region=la2&rol=top&pagina=2");

        assertThat(primera.get("total").asInt()).isEqualTo(200);
        assertThat(primera.get("totalPaginas").asInt()).isEqualTo(2);
        assertThat(primera.get("jugadores")).hasSize(100);
        assertThat(segunda.get("jugadores")).hasSize(100);
        assertThat(tercera.get("jugadores")).isEmpty();
        assertThat(tercera.get("total").asInt()).isEqualTo(200);
        assertThat(segunda.get("jugadores").get(0).get("rank").asInt()).isEqualTo(101);
        assertThat(segunda.get("jugadores").get(99).get("rank").asInt()).isEqualTo(200);
        assertThat(nombres(primera).get(0)).isEqualTo("J1");        // J0 es BOTTOM: queda fuera
        List<String> todos = new ArrayList<>(nombres(primera));
        todos.addAll(nombres(segunda));
        assertThat(todos).doesNotHaveDuplicates().hasSize(200);

        assertThat(leer("?region=la2&rol=bottom").get("total").asInt()).isEqualTo(50);
        assertThat(leer("?region=la2&campeon=22").get("total").asInt()).isEqualTo(50);
        assertThat(leer("?region=la2&rol=top&campeon=22").get("total").asInt()).isZero();
    }

    @Test
    void losFiltrosInvalidosDan400SinEcoYUnaInyeccionNoTocaLaTabla() throws Exception {
        sembrarFiltrables();
        int resumenes = jdbc.queryForObject("SELECT count(*) FROM apex_resumen", Integer.class);

        for (String consulta : List.of("?rol=support", "?rol=", "?rol=top&rol=jungle", "?rol=TOP%2CJUNGLE",
                "?rol=top%27%3B%20DROP%20TABLE%20apex_resumen%3B--", "?rol=%27%20OR%201%3D1%20--",
                "?campeon=abc", "?campeon=0", "?campeon=-1", "?campeon=10001", "?campeon=99999999999999999999",
                "?campeon=" + "9".repeat(300), "?campeon=1&campeon=2", "?campeon=1.5",
                "?campeon=7%3B%20DROP%20TABLE%20apex_resumen%3B--", "?campeon=7%20OR%201%3D1")) {
            var respuesta = pedir(consulta);
            assertThat(respuesta.statusCode()).as(consulta).isEqualTo(400);
            assertThat(respuesta.body()).contains("\"codigo\":\"PARAMETRO_INVALIDO\"");
            assertThat(respuesta.body()).doesNotContain("support").doesNotContain("DROP").doesNotContain("OR 1")
                    .doesNotContain("abc").doesNotContain("99999");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_resumen", Integer.class)).isEqualTo(resumenes);
        assertThat(pedir("?rol=TOP&campeon=10000").statusCode()).isEqualTo(200);
    }
}
