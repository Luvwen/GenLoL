package com.genlol.api.campeones;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

import com.genlol.api.apex.ReceptorDePartidas;
import com.genlol.api.riot.CronologiaRiot;
import com.genlol.api.riot.PartidaRiot;

import tools.jackson.databind.json.JsonMapper;

/**
 * Partidas y cronologías de Riot para los tests de la Muestra Apex. El participante {@code i} (0 a 9) usa el campeón
 * {@code base + i}, el Rol {@code ROLES[i % 5]}, compra el ítem {@code 1001 + i} y sube la habilidad {@code i % 4 + 1}.
 */
final class PartidasDeMuestra {

    static final List<String> ROLES = List.of("TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY");
    static final long INICIO = 1_766_000_000_000L;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private PartidasDeMuestra() {
    }

    static String puuid(String id, int i) {
        return "puuid-secreto-" + id + "-" + i;
    }

    static String participante(String puuid, int i, int campeon, boolean remake) {
        return "{\"puuid\":\"" + puuid + "\",\"riotIdGameName\":\"NombreSecreto" + i + "\",\"riotIdTagline\":\"TAG\","
                + "\"teamId\":" + (i < 5 ? 100 : 200) + ",\"teamPosition\":\"" + ROLES.get(i % 5) + "\",\"championId\":"
                + campeon + ",\"win\":" + (i < 5) + ",\"gameEndedInEarlySurrender\":" + remake
                + ",\"timePlayed\":1800,\"kills\":1,\"deaths\":1,\"assists\":1,\"totalMinionsKilled\":1,"
                + "\"neutralMinionsKilled\":1,\"goldEarned\":1,\"totalDamageDealtToChampions\":1,\"visionScore\":1,"
                + "\"damageDealtToObjectives\":1,\"turretKills\":0,\"dragonKills\":0,\"baronKills\":0,"
                + "\"summoner1Id\":4,\"summoner2Id\":14,\"perks\":{\"statPerks\":{\"offense\":5008,\"flex\":5010,"
                + "\"defense\":5001},\"styles\":[{\"description\":\"primaryStyle\",\"style\":8000,\"selections\":["
                + "{\"perk\":8005},{\"perk\":9111},{\"perk\":9104},{\"perk\":8014}]},{\"description\":\"subStyle\","
                + "\"style\":8400,\"selections\":[{\"perk\":8473},{\"perk\":8242}]}]}}";
    }

    static String detalle(String id, int cola, int base, IntFunction<String> puuids, int participantes,
            boolean remake) {
        List<String> lista = new ArrayList<>();
        for (int i = 0; i < participantes; i++) {
            lista.add(participante(puuids.apply(i), i, base + i, remake));
        }
        return "{\"metadata\":{\"matchId\":\"" + id + "\",\"participants\":[]},\"info\":{\"platformId\":\"LA2\","
                + "\"queueId\":" + cola + ",\"gameStartTimestamp\":" + INICIO
                + ",\"gameDuration\":1800,\"gameVersion\":\"16.24.123.4567\",\"participants\":["
                + String.join(",", lista) + "]}}";
    }

    static String detalle(String id, int base) {
        return detalle(id, 420, base, i -> puuid(id, i), 10, false);
    }

    /** Los números de participante van al revés que la lista del detalle: se cruzan por PUUID. */
    static String cronologia(String id, IntFunction<String> puuids) {
        List<String> participantes = new ArrayList<>();
        List<String> eventos = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            int numero = 10 - i;
            participantes.add("{\"participantId\":" + numero + ",\"puuid\":\"" + puuids.apply(i) + "\"}");
            eventos.add("{\"type\":\"SKILL_LEVEL_UP\",\"participantId\":" + numero + ",\"skillSlot\":" + (i % 4 + 1)
                    + ",\"levelUpType\":\"NORMAL\",\"timestamp\":1000}");
            eventos.add("{\"type\":\"ITEM_PURCHASED\",\"participantId\":" + numero + ",\"itemId\":" + (1001 + i)
                    + ",\"timestamp\":" + 1000 * (i + 1) + "}");
        }
        return "{\"metadata\":{\"matchId\":\"" + id + "\"},\"info\":{\"participants\":["
                + String.join(",", participantes) + "],\"frames\":[{\"events\":[" + String.join(",", eventos) + "]}]}}";
    }

    static String cronologia(String id) {
        return cronologia(id, i -> puuid(id, i));
    }

    static PartidaRiot partida(String json) {
        return JSON.readValue(json, PartidaRiot.class);
    }

    static CronologiaRiot leerCronologia(String json) {
        return JSON.readValue(json, CronologiaRiot.class);
    }

    static ReceptorDePartidas.Descargada descargada(String id, String json) {
        return new ReceptorDePartidas.Descargada(id, partida(json));
    }

    static ReceptorDePartidas.Descargada descargada(String id, int base) {
        return descargada(id, detalle(id, base));
    }
}
