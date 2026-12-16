package com.genlol.api.apex;

/**
 * El rango de un jugador Apex en una cola. {@code tier} es CHALLENGER, GRANDMASTER o MASTER;
 * {@code division} puede ser nula.
 */
public record EntradaApex(String tier, int ligaPuntos, String division, int victorias, int derrotas,
        boolean veterano, boolean inactivo, boolean nuevo, boolean racha) {
}
