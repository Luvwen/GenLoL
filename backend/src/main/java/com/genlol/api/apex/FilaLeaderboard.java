package com.genlol.api.apex;

import java.util.List;

/**
 * Un jugador del leaderboard (KAN-91): su entrada en la cola pedida y en la otra (nula si no está), sin
 * PUUID. {@code nombreJuego}, {@code etiqueta} e {@code iconoId} son nulos hasta enriquecerse (KAN-90).
 * {@code roles} y {@code campeones} (KAN-101) son los de su Resumen Apex; vacíos si no tiene o es insuficiente.
 */
public record FilaLeaderboard(String region, EntradaApex pedida, EntradaApex otra, String nombreJuego,
        String etiqueta, Integer iconoId, List<String> roles, List<Integer> campeones) {

    public FilaLeaderboard {
        roles = roles == null ? List.of() : List.copyOf(roles);
        campeones = campeones == null ? List.of() : List.copyOf(campeones);
    }

    /** Sin Resumen Apex. */
    public FilaLeaderboard(String region, EntradaApex pedida, EntradaApex otra, String nombreJuego, String etiqueta,
            Integer iconoId) {
        this(region, pedida, otra, nombreJuego, etiqueta, iconoId, List.of(), List.of());
    }
}
