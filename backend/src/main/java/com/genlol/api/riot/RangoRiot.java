package com.genlol.api.riot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Una entrada de League-v4 ({@code entries/by-puuid}): el rango de un PUUID en una cola. Solo los
 * campos que usa GenLoL; los valores no se confían y se validan al mapearlos.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RangoRiot(String queueType, String tier, String rank, Integer leaguePoints, Integer wins,
        Integer losses) {
}
