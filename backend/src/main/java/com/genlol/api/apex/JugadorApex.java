package com.genlol.api.apex;

/**
 * Un jugador con su rango en cada cola; nulo en la cola donde no está en Apex. {@code nombreJuego},
 * {@code etiqueta} e {@code iconoId} (KAN-90) son nulos mientras no se enriquecieron: la interfaz usa
 * un marcador de posición.
 */
public record JugadorApex(String puuid, EntradaApex solo, EntradaApex flex, String nombreJuego, String etiqueta,
        Integer iconoId) {

    /** Sin enriquecer: Riot ID e ícono nulos. */
    public JugadorApex(String puuid, EntradaApex solo, EntradaApex flex) {
        this(puuid, solo, flex, null, null, null);
    }
}
