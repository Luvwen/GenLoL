package com.genlol.api.campeones;

/** Partidas y victorias de un campeón en un Rol, con los filtros de tier y región aplicados. */
record Conteo(int partidas, int victorias) {

    static final Conteo CERO = new Conteo(0, 0);
}
