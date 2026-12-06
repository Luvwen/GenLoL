package com.genlol.api.riot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Respuesta de Account-v1. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CuentaRiot(String puuid, String gameName, String tagLine) {
}
