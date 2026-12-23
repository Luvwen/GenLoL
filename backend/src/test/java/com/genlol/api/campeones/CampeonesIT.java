package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.genlol.api.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Las estadísticas de campeón (KAN-106) de punta a punta con Partidas sembradas. Cada test usa ids de campeón
 * propios: así no dependen de datos ajenos ni de lo que haya quedado en la caché.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CampeonesIT {

    private static final int SOLO = 420;
    private static final Instant INICIO = Instant.parse("2026-09-01T12:00:00Z");
    private static final AtomicInteger PARTIDAS = new AtomicInteger();

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    /** Una Partida a sembrar en la que el jugador {@code jugador} usa {@code campeon}. */
    private record P(int campeon, String rol, boolean gano, int cola, boolean remake, String region, String parche,
            String jugador, boolean abandono) {

        static P de(int campeon, String rol, boolean gano) {
            return new P(campeon, rol, gano, SOLO, false, "la2", "16.1.1", "comun", false);
        }

        P cola(int otra) {
            return new P(campeon, rol, gano, otra, remake, region, parche, jugador, abandono);
        }

        P comoRemake() {
            return new P(campeon, rol, gano, cola, true, region, parche, jugador, abandono);
        }

        P en(String otra) {
            return new P(campeon, rol, gano, cola, remake, otra, parche, jugador, abandono);
        }

        P parche(String otro) {
            return new P(campeon, rol, gano, cola, remake, region, otro, jugador, abandono);
        }

        P de(String otro) {
            return new P(campeon, rol, gano, cola, remake, region, parche, otro, abandono);
        }

        P conAbandono() {
            return new P(campeon, rol, gano, cola, remake, region, parche, jugador, true);
        }
    }

    private long perfil(String nombre) {
        String puuid = "camp-" + nombre;
        jdbc.update("INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta) VALUES (?, 'la2', ?, 'CAMP') "
                + "ON CONFLICT (puuid) DO NOTHING", puuid, "Oculto " + nombre);
        return jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = ?", Long.class, puuid);
    }

    /** Una Partida 5v5 entera en una transacción: el trigger diferido exige los 10 Participantes al confirmar. */
    private void sembrar(P p) {
        tx.executeWithoutResult(estado -> {
            long partida = jdbc.queryForObject("INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, "
                    + "duracion_segundos, version_juego, es_remake) VALUES (?, ?, ?, ?, 1800, ?, ?) RETURNING id",
                    Long.class, "CAMP_" + PARTIDAS.incrementAndGet(), p.region(), p.cola(), Timestamp.from(INICIO),
                    p.parche(), p.remake());
            participante(partida, perfil(p.jugador()), 100, p.rol(), p.campeon(), p.gano(), p.abandono());
            for (int i = 1; i < 10; i++) {
                participante(partida, perfil("relleno-" + i), i < 5 ? 100 : 200, "TOP", 888000 + i, false, false);
            }
        });
    }

    private void participante(long partida, long perfil, int equipo, String rol, int campeon, boolean gano,
            boolean abandono) {
        jdbc.update("INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, abandono, "
                + "asesinatos, muertes, asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, "
                + "dragones, barones) VALUES (?, ?, ?, ?, ?, ?, ?, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0)",
                partida, perfil, equipo, rol, campeon, gano, abandono);
    }

    private void rango(String jugador, int cola, String tier, Instant registrado) {
        jdbc.update("INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas, "
                + "registrado_en) VALUES (?, ?, ?, 'I', 0, 0, 0, ?)", perfil(jugador), cola, tier,
                Timestamp.from(registrado));
    }

    private HttpResponse<String> pedir(String ruta) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode leer(int campeon, String consulta) throws Exception {
        var respuesta = pedir("/campeones/" + campeon + "/estadisticas" + consulta);
        assertThat(respuesta.statusCode()).isEqualTo(200);
        assertThat(respuesta.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store");
        assertThat(respuesta.body().toLowerCase()).doesNotContain("puuid").doesNotContain("camp-")
                .doesNotContain("camp_").doesNotContain("oculto").doesNotContain("nombre").doesNotContain("perfil");
        return json.readTree(respuesta.body());
    }

    private static List<Integer> posiciones(JsonNode respuesta) {
        List<Integer> partidas = new ArrayList<>();
        List<String> roles = new ArrayList<>();
        respuesta.get("posiciones").forEach(p -> {
            roles.add(p.get("rol").asString());
            partidas.add(p.get("partidas").asInt());
        });
        assertThat(roles).containsExactly("TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY");
        return partidas;
    }

    private static void esperar(JsonNode respuesta, int partidas, int victorias) {
        assertThat(respuesta.get("partidas").asInt()).isEqualTo(partidas);
        assertThat(respuesta.get("victorias").asInt()).isEqualTo(victorias);
    }

    @Test
    void cuentaSoloRankedSoloDuoSinRemakesIncluyendoAbandonos() throws Exception {
        P base = P.de(610001, "MIDDLE", true);
        sembrar(base);
        sembrar(P.de(610001, "MIDDLE", false).conAbandono());
        sembrar(base.cola(440));
        sembrar(base.cola(450));
        sembrar(base.comoRemake());

        JsonNode respuesta = leer(610001, "");

        esperar(respuesta, 2, 1);
        assertThat(respuesta.get("campeonId").asInt()).isEqualTo(610001);
        assertThat(posiciones(respuesta)).containsExactly(0, 0, 2, 0, 0);
    }

    @Test
    void elWinrateYLasPosicionesMezclanParchesYExcluyenElRolNulo() throws Exception {
        sembrar(P.de(610002, "TOP", true).parche("14.1.1"));
        sembrar(P.de(610002, "TOP", true).parche("15.20.1"));
        sembrar(P.de(610002, "TOP", false).parche("16.1.1"));
        sembrar(P.de(610002, "JUNGLE", false));
        sembrar(P.de(610002, null, true));

        JsonNode respuesta = leer(610002, "");

        esperar(respuesta, 3, 2);
        assertThat(respuesta.get("rol").asString()).isEqualTo("TOP");
        assertThat(respuesta.get("winrate").asDouble()).isEqualTo(66.7);
        assertThat(respuesta.get("tier").isNull()).isTrue();
        assertThat(respuesta.get("region").isNull()).isTrue();
        assertThat(posiciones(respuesta)).containsExactly(3, 1, 0, 0, 0);
    }

    @Test
    void conRolSeAplicaElPedidoYSinRolElMasJugado() throws Exception {
        sembrar(P.de(610003, "UTILITY", true));
        sembrar(P.de(610003, "UTILITY", true));
        sembrar(P.de(610003, "BOTTOM", false));

        JsonNode sinRol = leer(610003, "");
        assertThat(sinRol.get("rol").asString()).isEqualTo("UTILITY");
        esperar(sinRol, 2, 2);

        JsonNode conRol = leer(610003, "?rol=bottom");
        assertThat(conRol.get("rol").asString()).isEqualTo("BOTTOM");
        esperar(conRol, 1, 0);
        assertThat(conRol.get("winrate").asDouble()).isZero();
        assertThat(posiciones(conRol)).containsExactly(0, 0, 0, 1, 2);
    }

    /** Los mismos casos que {@code TierDelParticipante} (KAN-81). */
    @Test
    void elTierEsElUltimoRangoHastaElInicioOElUltimoDeLaColaSiNoHayPrevio() throws Exception {
        int campeon = 610004;
        // Previo: vale el último antes del inicio (GOLD), no el anterior ni el posterior.
        rango("previo", SOLO, "SILVER", INICIO.minusSeconds(7200));
        rango("previo", SOLO, "GOLD", INICIO.minusSeconds(60));
        rango("previo", SOLO, "DIAMOND", INICIO.plusSeconds(60));
        // Justo en el instante del inicio: cuenta como previo.
        rango("justo", SOLO, "SILVER", INICIO.minusSeconds(60));
        rango("justo", SOLO, "PLATINUM", INICIO);
        // Solo posteriores: el último de la cola.
        rango("posterior", SOLO, "IRON", INICIO.plusSeconds(60));
        rango("posterior", SOLO, "EMERALD", INICIO.plusSeconds(120));
        // Los registros de otra cola no cuentan.
        rango("flex", 440, "MASTER", INICIO.minusSeconds(60));
        for (String jugador : List.of("previo", "justo", "posterior", "flex", "sin-rango")) {
            sembrar(P.de(campeon, "MIDDLE", true).de(jugador));
        }

        for (String tier : List.of("GOLD", "PLATINUM", "EMERALD")) {
            JsonNode respuesta = leer(campeon, "?tier=" + tier.toLowerCase());
            assertThat(respuesta.get("tier").asString()).isEqualTo(tier);
            assertThat(respuesta.get("partidas").asInt()).as(tier).isEqualTo(1);
        }
        for (String tier : List.of("SILVER", "DIAMOND", "IRON", "MASTER")) {
            assertThat(leer(campeon, "?tier=" + tier).get("partidas").asInt()).as(tier).isZero();
        }
        esperar(leer(campeon, ""), 5, 5);   // sin filtro de tier cuentan también los que no tienen
    }

    @Test
    void filtraPorRegionYSinElLaMezclaTodas() throws Exception {
        sembrar(P.de(610005, "TOP", true).en("la2"));
        sembrar(P.de(610005, "TOP", false).en("euw1"));
        sembrar(P.de(610005, "JUNGLE", true).en("euw1"));
        sembrar(P.de(610005, "JUNGLE", true).en("euw1"));

        JsonNode la2 = leer(610005, "?region=LA2");
        assertThat(la2.get("region").asString()).isEqualTo("la2");
        assertThat(la2.get("rol").asString()).isEqualTo("TOP");
        esperar(la2, 1, 1);
        assertThat(posiciones(la2)).containsExactly(1, 0, 0, 0, 0);

        assertThat(leer(610005, "?region=euw1").get("rol").asString()).isEqualTo("JUNGLE");

        JsonNode todas = leer(610005, "?region=");
        assertThat(todas.get("region").isNull()).isTrue();
        assertThat(posiciones(todas)).containsExactly(2, 2, 0, 0, 0);
    }

    @Test
    void losTresFiltrosSeCombinan() throws Exception {
        int campeon = 610006;
        rango("oro", SOLO, "GOLD", INICIO.minusSeconds(60));
        rango("plata", SOLO, "SILVER", INICIO.minusSeconds(60));
        P buena = P.de(campeon, "MIDDLE", true).de("oro").en("la2");
        sembrar(buena);
        sembrar(P.de(campeon, "TOP", false).de("oro").en("la2"));      // falla solo el rol
        sembrar(P.de(campeon, "MIDDLE", false).de("plata").en("la2"));   // falla solo el tier
        sembrar(P.de(campeon, "MIDDLE", false).de("oro").en("la1"));     // falla solo la región

        JsonNode respuesta = leer(campeon, "?rol=MIDDLE&tier=GOLD&region=la2");

        esperar(respuesta, 1, 1);
        assertThat(respuesta.get("winrate").asDouble()).isEqualTo(100.0);
        assertThat(posiciones(respuesta)).containsExactly(1, 0, 1, 0, 0);
    }

    @Test
    void sinPartidasResponde200ConCerosYWinrateNulo() throws Exception {
        sembrar(P.de(610007, "TOP", true));

        for (var caso : List.of(leer(610999, ""), leer(610007, "?tier=CHALLENGER&region=kr"))) {
            esperar(caso, 0, 0);
            assertThat(caso.get("rol").isNull()).isTrue();
            assertThat(caso.get("winrate").isNull()).isTrue();
            assertThat(posiciones(caso)).containsExactly(0, 0, 0, 0, 0);
        }
    }

    @Test
    void losParametrosInvalidosDan400ProblemJsonSinEcoDelValor() throws Exception {
        for (String[] caso : new String[][] {{"/campeones/0/estadisticas", "0"},
                {"/campeones/1234567/estadisticas", "1234567"}, {"/campeones/zzz/estadisticas", "zzz"},
                {"/campeones/1/estadisticas?rol=MEDIO", "MEDIO"}, {"/campeones/1/estadisticas?tier=MADERA", "MADERA"},
                {"/campeones/1/estadisticas?region=xx9", "xx9"},
                {"/campeones/1/estadisticas?tier=GOLD%27%3B--", "GOLD'"}}) {
            var respuesta = pedir(caso[0]);
            assertThat(respuesta.statusCode()).as(caso[0]).isEqualTo(400);
            assertThat(respuesta.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
            JsonNode problema = json.readTree(respuesta.body());
            assertThat(problema.get("codigo").asString()).isEqualTo("PARAMETRO_INVALIDO");
            if (!caso[1].equals("0")) {
                // "instance" es la ruta pedida (lo agrega Spring en toda la API), sin la consulta.
                assertThat(problema.get("detail").asString()).doesNotContain(caso[1]);
                if (caso[0].contains("?")) {
                    assertThat(respuesta.body()).doesNotContain(caso[1]);
                }
            }
        }
    }
}
