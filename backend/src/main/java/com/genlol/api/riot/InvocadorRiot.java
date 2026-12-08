package com.genlol.api.riot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Summoner-v4 ({@code summoners/by-puuid}): ícono y nivel actuales del invocador (KAN-56). Solo los
 * campos que usa GenLoL; los valores no se confían y se validan al guardarlos.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InvocadorRiot(Long profileIconId, Long summonerLevel) {
}
