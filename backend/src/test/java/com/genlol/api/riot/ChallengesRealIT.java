package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verificación manual (KAN-28): qué campos usados por los rasgos de estilo trae Match-v5 en cada
 * cola evaluable. Consume cuota; solo corre con {@code RIOT_SMOKE=true} y RIOT_API_KEY. Imprime una
 * tabla campo × cola con cuántos Participantes lo traen (sin datos personales).
 */
@EnabledIfEnvironmentVariable(named = "RIOT_SMOKE", matches = "true")
class ChallengesRealIT {

    static final List<String> CHALLENGES = List.of("laneMinionsFirst10Minutes", "jungleCsBefore10Minutes",
            "takedownsFirstXMinutes", "controlWardsPlaced", "wardTakedowns", "killParticipation",
            "killsNearEnemyTurret");
    static final List<String> PARTICIPANTE = List.of("wardsPlaced", "wardsKilled", "detectorWardsPlaced", "deaths");
    /** Jugador público inicial (el mismo que RiotClientRealIT); se puede cambiar con RIOT_SMOKE_JUGADOR. */
    static final String JUGADOR = System.getenv().getOrDefault("RIOT_SMOKE_JUGADOR", "Hide on bush/KR1");

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String clave = System.getenv("RIOT_API_KEY");

    private JsonNode get(String url) throws Exception {
        var r = http.send(HttpRequest.newBuilder(URI.create(url)).header("X-Riot-Token", clave).build(),
                HttpResponse.BodyHandlers.ofString());
        // Sin Riot IDs ni PUUIDs en el mensaje de un assert que falle.
        assertThat(r.statusCode()).as(url.replaceAll("by-(puuid|riot-id)/.+?(/ids|$)", "by-$1/***$2")).isEqualTo(200);
        Thread.sleep(1300);   // muy por debajo de 100 cada 2 min
        return json.readTree(r.body());
    }

    @Test
    void camposDeEstiloPorCola() throws Exception {
        String[] id = JUGADOR.split("/");
        String puuid = get("https://asia.api.riotgames.com/riot/account/v1/accounts/by-riot-id/"
                + URLEncoder.encode(id[0], StandardCharsets.UTF_8).replace("+", "%20") + "/" + id[1]).get("puuid").asString();
        Map<String, Map<Integer, int[]>> tabla = new TreeMap<>();
        java.util.Deque<String> candidatos = new java.util.ArrayDeque<>(List.of(puuid));
        java.util.Set<String> vistos = new java.util.HashSet<>();
        for (int cola : new int[] {420, 440, 400}) {
            List<String> ids = new java.util.ArrayList<>();
            for (int intento = 0; ids.size() < 3 && intento < 12 && !candidatos.isEmpty(); intento++) {
                String quien = candidatos.poll();
                candidatos.add(quien);
                for (JsonNode i : get("https://asia.api.riotgames.com/lol/match/v5/matches/by-puuid/" + quien
                        + "/ids?start=0&count=3&queue=" + cola)) {
                    if (ids.size() < 3 && vistos.add(i.asString())) {
                        ids.add(i.asString());
                    }
                }
            }
            for (String idPartida : ids) {
                JsonNode partida = get("https://asia.api.riotgames.com/lol/match/v5/matches/" + idPartida);
                for (JsonNode p : partida.get("info").get("participants")) {
                    if (candidatos.size() < 40) {
                        candidatos.add(p.get("puuid").asString());
                    }
                    for (String c : CHALLENGES) {
                        JsonNode v = p.path("challenges").path(c);
                        int[] celda = tabla.computeIfAbsent("challenges." + c, k -> new TreeMap<>())
                                .computeIfAbsent(cola, k -> new int[2]);
                        celda[1]++;
                        if (v.isNumber()) {
                            celda[0]++;
                        }
                    }
                    for (String c : PARTICIPANTE) {
                        int[] celda = tabla.computeIfAbsent(c, k -> new TreeMap<>()).computeIfAbsent(cola, k -> new int[2]);
                        celda[1]++;
                        if (p.path(c).isNumber()) {
                            celda[0]++;
                        }
                    }
                }
                System.out.println("PARTIDA cola=" + cola + " version=" + partida.get("info").get("gameVersion").asString());
            }
        }
        tabla.forEach((campo, porCola) -> {
            var linea = new StringBuilder("CAMPO ").append(campo);
            porCola.forEach((cola, c) -> linea.append(" | ").append(cola).append(": ").append(c[0]).append("/").append(c[1]));
            System.out.println(linea);
        });
    }
}
