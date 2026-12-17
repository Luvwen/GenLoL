package com.genlol.api.apex;

/**
 * Filtros opcionales del leaderboard (KAN-102): rol ({@code TOP}, {@code JUNGLE}, {@code MIDDLE},
 * {@code BOTTOM} o {@code UTILITY}, ya validado por el controlador) y/o campeón (id positivo). Con alguno
 * presente solo salen los jugadores con Resumen Apex que lo cumplan; con ambos, los dos a la vez.
 */
public record FiltroLeaderboard(String rol, Integer campeon) {

    public static final FiltroLeaderboard SIN_FILTRO = new FiltroLeaderboard(null, null);

    public boolean activo() {
        return rol != null || campeon != null;
    }
}
