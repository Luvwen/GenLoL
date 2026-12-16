package com.genlol.api.apex;

/**
 * Un jugador del leaderboard (KAN-91): su entrada en la cola pedida y en la otra (nula si no está), sin
 * PUUID. {@code nombreJuego}, {@code etiqueta} e {@code iconoId} son nulos hasta enriquecerse (KAN-90).
 */
public record FilaLeaderboard(String region, EntradaApex pedida, EntradaApex otra, String nombreJuego,
        String etiqueta, Integer iconoId) {
}
