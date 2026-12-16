package com.genlol.api.riot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Un jugador de una liga Apex. Solo los campos que usa GenLoL; los valores no se confían y se validan
 * al mapearlos. Riot ya no manda summonerId ni nombre de liga.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EntradaApexRiot(String puuid, Integer leaguePoints, String rank, Integer wins, Integer losses,
        Boolean veteran, Boolean inactive, Boolean freshBlood, Boolean hotStreak) {
}
