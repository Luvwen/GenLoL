package com.genlol.api.riot;

/**
 * Tiers Apex de League-v4, lista cerrada, del más alto al más bajo. {@code segmento} es el de la ruta
 * ({@code challengerleagues}...) y {@link #name()} el código de la tabla {@code tier}.
 */
public enum TierApex {
    CHALLENGER("challengerleagues"),
    GRANDMASTER("grandmasterleagues"),
    MASTER("masterleagues");

    private final String segmento;

    TierApex(String segmento) {
        this.segmento = segmento;
    }

    public String segmento() {
        return segmento;
    }

    /** Verdadero si este tier es más alto que {@code otro}. */
    public boolean superiorA(TierApex otro) {
        return ordinal() < otro.ordinal();
    }
}
