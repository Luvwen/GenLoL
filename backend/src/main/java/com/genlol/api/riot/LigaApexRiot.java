package com.genlol.api.riot;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Respuesta de League-v4 {@code challengerleagues|grandmasterleagues|masterleagues/by-queue} (KAN-89). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LigaApexRiot(String tier, String queue, List<EntradaApexRiot> entries) {
}
