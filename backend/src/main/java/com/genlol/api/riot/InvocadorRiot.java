package com.genlol.api.riot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Summoner-v4 ({@code summoners/by-puuid}): ícono y nivel actuales del invocador (KAN-56). Solo los
 * campos que usa GenLoL; los valores no se confían y se validan al guardarlos.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InvocadorRiot(Long profileIconId, Long summonerLevel) {

    /** Tope del ícono: id de ícono de Data Dragon razonable. */
    public static final long ICONO_MAXIMO = 99_999;

    /** El ícono si está en rango (0 a {@link #ICONO_MAXIMO}); nulo si falta o no es válido, para no pisar uno guardado. */
    public Integer iconoValido() {
        return profileIconId != null && profileIconId >= 0 && profileIconId <= ICONO_MAXIMO
                ? profileIconId.intValue() : null;
    }
}
