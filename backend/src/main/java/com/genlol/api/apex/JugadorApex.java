package com.genlol.api.apex;

/** Un jugador con su rango en cada cola; nulo en la cola donde no está en Apex. */
public record JugadorApex(String puuid, EntradaApex solo, EntradaApex flex) {
}
