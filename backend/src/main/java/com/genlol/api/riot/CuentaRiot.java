package com.genlol.api.riot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Respuesta de Account-v1 de Riot. En el dominio de GenLoL corresponde a un Perfil. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CuentaRiot(String puuid, String gameName, String tagLine) {

    /** Enmascarado: PUUID y Riot ID son datos personales. */
    @Override
    public String toString() {
        return "CuentaRiot[***]";
    }
}
