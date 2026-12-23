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
            List<Participante> participants,
            // Objetivos (KAN-45) y baneos (KAN-114) por equipo: como JsonNode, se validan en ObjetivosEquipo y Baneos.
            JsonNode teams) {

        /** Sin equipos: para armar Partidas en tests. */
        public Info(String platformId, int queueId, long gameStartTimestamp, long gameDuration, String gameVersion,
                List<Participante> participants) {
            this(platformId, queueId, gameStartTimestamp, gameDuration, gameVersion, participants, null);
        }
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
            // Ítems, hechizos, runas y nivel de campeón (KAN-45): como JsonNode por el mismo motivo
            // que el estilo. Se validan en Equipamiento.
            JsonNode item0,
            JsonNode item1,
            JsonNode item2,
            JsonNode item3,
            JsonNode item4,
            JsonNode item5,
            JsonNode item6,
            JsonNode summoner1Id,
            JsonNode summoner2Id,
            JsonNode perks,
            JsonNode champLevel,
            // Pestaña Equipos (KAN-79): daño recibido y nivel de invocador de la Partida; también
            // JsonNode, se validan en DatosEquipos.
            JsonNode totalDamageTaken,
            JsonNode summonerLevel) {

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
                    damageDealtToObjectives, turretKills, dragonKills, baronKills, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null);
        }
    }
}
