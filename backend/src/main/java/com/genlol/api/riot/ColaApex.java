package com.genlol.api.riot;

/**
 * Colas con snapshot Apex (KAN-89), lista cerrada: es la única fuente de los segmentos de la URL de
 * League-v4 {@code by-queue}. {@code colaId} es el queueId del catálogo {@code cola}.
 */
public enum ColaApex {
    SOLO("RANKED_SOLO_5x5", 420),
    FLEX("RANKED_FLEX_SR", 440);

    private final String codigoRiot;
    private final int colaId;

    ColaApex(String codigoRiot, int colaId) {
        this.codigoRiot = codigoRiot;
        this.colaId = colaId;
    }

    /** Valor de {@code queue} de Riot, tal como va en la ruta. */
    public String codigoRiot() {
        return codigoRiot;
    }

    public int colaId() {
        return colaId;
    }
}
