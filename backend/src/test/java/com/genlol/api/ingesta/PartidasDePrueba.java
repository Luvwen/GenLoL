package com.genlol.api.ingesta;

import java.util.ArrayList;
import java.util.List;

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
}
