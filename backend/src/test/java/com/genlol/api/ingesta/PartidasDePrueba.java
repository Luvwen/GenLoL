package com.genlol.api.ingesta;

import java.util.ArrayList;
import java.util.List;

import com.genlol.api.riot.CronologiaRiot;
import com.genlol.api.riot.PartidaRiot;

/** Partidas de Riot armadas para tests (objeto y JSON). */
final class PartidasDePrueba {

    private PartidasDePrueba() {
    }

    static PartidaRiot.Participante participante(String puuid, int equipo, String rol, int tiempoJugado, boolean remake) {
        return new PartidaRiot.Participante(puuid, "Nombre " + puuid.substring(0, Math.min(6, puuid.length())), "TAG",
                equipo, rol, 64, equipo == 100, remake, tiempoJugado, 5, 3, 7, 150, 30, 11000, 20000, 25, 5000, 1, 2, 0);
    }

    static PartidaRiot partida(String id, int cola, int duracion, List<PartidaRiot.Participante> jugadores) {
        return new PartidaRiot(new PartidaRiot.Metadata(id, jugadores.stream().map(PartidaRiot.Participante::puuid).toList()),
                new PartidaRiot.Info("LA2", cola, 1767225600000L, duracion, "16.1.123.4567", jugadores));
    }

    /** Diez jugadores: el buscado y nueve más (puuids únicos por Partida). */
    static List<PartidaRiot.Participante> diez(String puuidBuscado, String id) {
        String[] roles = {"TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY"};
        List<PartidaRiot.Participante> lista = new ArrayList<>();
        lista.add(participante(puuidBuscado, 100, "TOP", 1800, false));
        for (int i = 1; i < 10; i++) {
            lista.add(participante(id.toLowerCase().replace('_', '-') + "-j" + i, i < 5 ? 100 : 200, roles[i % 5], 1800, false));
        }
        return lista;
    }

    static String json(String id, String puuidBuscado, int cola, int jugadores) {
        return json(id, puuidBuscado, cola, jugadores, id.toLowerCase().replace('_', '-'));
    }

    /** Con {@code prefijoOtros} se controla el PUUID de los demás jugadores (para compartirlos entre Partidas). */
    static String json(String id, String puuidBuscado, int cola, int jugadores, String prefijoOtros) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"metadata\":{\"matchId\":\"").append(id).append("\",\"participants\":[]},")
                .append("\"info\":{\"platformId\":\"LA2\",\"queueId\":").append(cola)
                .append(",\"gameStartTimestamp\":1767225600000,\"gameDuration\":1800,\"gameVersion\":\"16.1.1\",")
                .append("\"participants\":[");
        for (int i = 0; i < jugadores; i++) {
            String puuid = i == 0 ? puuidBuscado : prefijoOtros + "-j" + i;
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"puuid\":\"").append(puuid).append("\",\"riotIdGameName\":\"J").append(i)
                    .append("\",\"riotIdTagline\":\"LAS\",\"teamId\":").append(i < 5 ? 100 : 200)
                    .append(",\"teamPosition\":\"TOP\",\"championId\":1,\"win\":").append(i < 5)
                    .append(",\"gameEndedInEarlySurrender\":false,\"timePlayed\":1800,\"kills\":1,\"deaths\":1,")
                    .append("\"assists\":1,\"totalMinionsKilled\":100,\"neutralMinionsKilled\":10,\"goldEarned\":9000,")
                    .append("\"totalDamageDealtToChampions\":12000,\"visionScore\":20,\"damageDealtToObjectives\":3000,")
                    .append("\"turretKills\":1,\"dragonKills\":0,\"baronKills\":0,")
                    .append("\"profileIcon\":").append(1000 + i).append(",\"summonerLevel\":").append(100 + i).append('}');
        }
        return sb.append("]}}").toString();
    }

    /**
     * Partida con estadísticas distintas por jugador (el i-ésimo hace más que el anterior) y Roles
     * reales. {@code abandona} = índice del jugador que juega solo 10 de 30 minutos, o -1.
     */
    static String jsonVariado(String id, String puuidBuscado, int cola, int abandona) {
        String[] roles = {"TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY"};
        String prefijo = id.toLowerCase().replace('_', '-');
        StringBuilder sb = new StringBuilder();
        sb.append("{\"metadata\":{\"matchId\":\"").append(id).append("\",\"participants\":[]},")
                .append("\"info\":{\"platformId\":\"LA2\",\"queueId\":").append(cola)
                .append(",\"gameStartTimestamp\":1767225600000,\"gameDuration\":1800,\"gameVersion\":\"16.1.1\",")
                .append("\"participants\":[");
        for (int i = 0; i < 10; i++) {
            String puuid = i == 0 ? puuidBuscado : prefijo + "-j" + i;
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"puuid\":\"").append(puuid).append("\",\"riotIdGameName\":\"J").append(i)
                    .append("\",\"riotIdTagline\":\"LAS\",\"teamId\":").append(i < 5 ? 100 : 200)
                    .append(",\"teamPosition\":\"").append(roles[i % 5]).append("\",\"championId\":1,\"win\":").append(i < 5)
                    .append(",\"gameEndedInEarlySurrender\":false,\"timePlayed\":").append(i == abandona ? 600 : 1800)
                    .append(",\"kills\":").append(i).append(",\"deaths\":").append(10 - i)
                    .append(",\"assists\":").append(i).append(",\"totalMinionsKilled\":").append(100 + 10 * i)
                    .append(",\"neutralMinionsKilled\":0,\"goldEarned\":").append(8000 + 500 * i)
                    .append(",\"totalDamageDealtToChampions\":").append(10000 + 2000 * i)
                    .append(",\"visionScore\":").append(10 + 3 * i).append(",\"damageDealtToObjectives\":").append(1000 + 700 * i)
                    .append(",\"turretKills\":0,\"dragonKills\":0,\"baronKills\":0}");
        }
        return sb.append("]}}").toString();
    }

    /** Ítems, hechizos, runas y nivel de un jugador como en Match-v5 (slots 2, 4 y 5 vacíos). */
    static final String EQUIPAMIENTO = "\"item0\":3006,\"item1\":3031,\"item2\":0,\"item3\":6672,\"item4\":0,"
            + "\"item5\":0,\"item6\":3340,\"summoner1Id\":4,\"summoner2Id\":14,\"champLevel\":16,"
            + "\"totalDamageTaken\":15000,\"wardsPlaced\":12,\"wardsKilled\":3,\"detectorWardsPlaced\":2,"
            + "\"perks\":{\"statPerks\":{\"defense\":5001,\"flex\":5008,\"offense\":5005},\"styles\":["
            + "{\"description\":\"primaryStyle\",\"style\":8000,\"selections\":[{\"perk\":8005,\"var1\":1},{\"perk\":9111}]},"
            + "{\"description\":\"subStyle\",\"style\":8100,\"selections\":[{\"perk\":8139}]}]}";

    /** info.teams como en Match-v5: el 100 gana con 8 torres, 3 dragones y 1 barón. */
    static final String EQUIPOS = "[{\"teamId\":100,\"win\":true,\"bans\":[],\"objectives\":{"
            + "\"baron\":{\"first\":true,\"kills\":1},\"champion\":{\"first\":true,\"kills\":30},"
            + "\"dragon\":{\"first\":true,\"kills\":3},\"inhibitor\":{\"first\":true,\"kills\":1},"
            + "\"riftHerald\":{\"first\":true,\"kills\":1},\"tower\":{\"first\":true,\"kills\":8}}},"
            + "{\"teamId\":200,\"win\":false,\"bans\":[],\"objectives\":{"
            + "\"baron\":{\"first\":false,\"kills\":0},\"champion\":{\"first\":false,\"kills\":12},"
            + "\"dragon\":{\"first\":false,\"kills\":1},\"inhibitor\":{\"first\":false,\"kills\":0},"
            + "\"riftHerald\":{\"first\":false,\"kills\":0},\"tower\":{\"first\":false,\"kills\":3}}}]";

    /**
     * Partida de diez con los datos de KAN-45 en todos los jugadores y en info.teams. Con
     * {@code equipamientoPrimero} se reemplazan los campos de equipamiento del primer jugador
     * (fragmento JSON sin llaves; "" = sin esos campos) y con {@code equipos} el valor de info.teams
     * (null = sin el campo).
     */
    static String jsonCompleto(String id, String puuidBuscado, String equipamientoPrimero, String equipos) {
        String base = json(id, puuidBuscado, 420, 10);
        StringBuilder sb = new StringBuilder();
        int desde = 0;
        // Cada jugador del JSON base termina en su nivel de invocador: los campos van antes de su "}".
        for (int jugador = 0, nivel; (nivel = base.indexOf("\"summonerLevel\":", desde)) >= 0; jugador++) {
            int fin = base.indexOf('}', nivel);
            String extra = jugador == 0 && equipamientoPrimero != null ? equipamientoPrimero : EQUIPAMIENTO;
            sb.append(base, desde, fin).append(extra.isEmpty() ? "" : "," + extra);
            desde = fin;
        }
        sb.append(base.substring(desde));
        String completo = sb.toString();
        return equipos == null ? completo
                : completo.substring(0, completo.length() - 2) + ",\"teams\":" + equipos + "}}";
    }

    /**
     * Cronología de Match-v5 de una Partida de {@link #json}: los diez jugadores en orden y, en un solo
     * cuadro, los eventos dados (objetos JSON separados por coma).
     */
    static String cronologia(String id, String puuidBuscado, String eventos) {
        StringBuilder sb = new StringBuilder("{\"metadata\":{\"dataVersion\":\"2\",\"matchId\":\"").append(id)
                .append("\"},\"info\":{\"frameInterval\":60000,\"participants\":[");
        for (int i = 0; i < 10; i++) {
            String puuid = i == 0 ? puuidBuscado : id.toLowerCase().replace('_', '-') + "-j" + i;
            sb.append(i == 0 ? "" : ",").append("{\"participantId\":").append(i + 1).append(",\"puuid\":\"")
                    .append(puuid).append("\"}");
        }
        return sb.append("],\"frames\":[{\"timestamp\":0,\"participantFrames\":{\"1\":{\"totalGold\":500}},\"events\":[")
                .append(eventos).append("]}]}}").toString();
    }

    /** Del primer jugador: compra 1055 y 2003, sube Q y W, y vende 2003. Del segundo: compra y deshace 1001. */
    static final String EVENTOS = "{\"type\":\"PAUSE_END\",\"timestamp\":0,\"realTimestamp\":1767225600000},"
            + "{\"type\":\"ITEM_PURCHASED\",\"timestamp\":5400,\"participantId\":1,\"itemId\":1055},"
            + "{\"type\":\"ITEM_PURCHASED\",\"timestamp\":6100,\"participantId\":1,\"itemId\":2003},"
            + "{\"type\":\"ITEM_PURCHASED\",\"timestamp\":7000,\"participantId\":2,\"itemId\":1001},"
            + "{\"type\":\"ITEM_UNDO\",\"timestamp\":8000,\"participantId\":2,\"beforeId\":1001,\"afterId\":0,\"goldGain\":300},"
            + "{\"type\":\"SKILL_LEVEL_UP\",\"timestamp\":30000,\"participantId\":1,\"skillSlot\":1,\"levelUpType\":\"NORMAL\"},"
            + "{\"type\":\"SKILL_LEVEL_UP\",\"timestamp\":95000,\"participantId\":1,\"skillSlot\":2,\"levelUpType\":\"NORMAL\"},"
            + "{\"type\":\"ITEM_SOLD\",\"timestamp\":600999,\"participantId\":1,\"itemId\":2003}";

    static CronologiaRiot leerCronologia(String json) {
        return tools.jackson.databind.json.JsonMapper.builder().build().readValue(json, CronologiaRiot.class);
    }

    static PartidaRiot leer(String json) {
        return tools.jackson.databind.json.JsonMapper.builder().build().readValue(json, PartidaRiot.class);
    }
}
