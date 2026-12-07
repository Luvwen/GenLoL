package com.genlol.api.riot;

import tools.jackson.databind.JsonNode;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Detalle de Match-v5, solo con los campos que usa GenLoL. Los demás se ignoran. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PartidaRiot(Metadata metadata, Info info) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Metadata(String matchId, List<String> participants) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Info(
            String platformId,
            int queueId,
            long gameStartTimestamp,
            long gameDuration,
            String gameVersion,
            List<Participante> participants) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Participante(
            String puuid,
            String riotIdGameName,
            String riotIdTagline,
            int teamId,
            String teamPosition,
            int championId,
            boolean win,
            boolean gameEndedInEarlySurrender,
            int timePlayed,
            int kills,
            int deaths,
            int assists,
            int totalMinionsKilled,
            int neutralMinionsKilled,
            int goldEarned,
            int totalDamageDealtToChampions,
            int visionScore,
            int damageDealtToObjectives,
            int turretKills,
            int dragonKills,
            int baronKills,
            // Estilo de juego (KAN-28): como JsonNode para que un valor malformado quede null sin
            // romper la Partida. Se validan en EstiloDeJuego.
            JsonNode wardsPlaced,
            JsonNode wardsKilled,
            JsonNode detectorWardsPlaced,
            JsonNode challenges,
            // Ícono y nivel del Perfil en esa Partida (KAN-39): nulos si Riot no los manda.
            Integer profileIcon,
            Integer summonerLevel) {

        /**
         * Sin datos de estilo: para armar Partidas en tests. Jackson usa el constructor canónico (los
         * records sin {@code @JsonCreator} siempre lo hacen).
         */
        public Participante(String puuid, String riotIdGameName, String riotIdTagline, int teamId,
                String teamPosition, int championId, boolean win, boolean gameEndedInEarlySurrender,
                int timePlayed, int kills, int deaths, int assists, int totalMinionsKilled,
                int neutralMinionsKilled, int goldEarned, int totalDamageDealtToChampions, int visionScore,
                int damageDealtToObjectives, int turretKills, int dragonKills, int baronKills) {
            this(puuid, riotIdGameName, riotIdTagline, teamId, teamPosition, championId, win,
                    gameEndedInEarlySurrender, timePlayed, kills, deaths, assists, totalMinionsKilled,
                    neutralMinionsKilled, goldEarned, totalDamageDealtToChampions, visionScore,
                    damageDealtToObjectives, turretKills, dragonKills, baronKills, null, null, null, null, null, null);
        }
    }
}
