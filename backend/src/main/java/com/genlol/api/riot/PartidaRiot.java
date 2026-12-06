package com.genlol.api.riot;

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
            int baronKills) {
    }
}
