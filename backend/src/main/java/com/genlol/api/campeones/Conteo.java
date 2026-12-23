package com.genlol.api.campeones;

/**
 * Partidas y victorias de un campeón en un Rol, con los filtros de tier y región aplicados.
 *
 * @param muestra cuántas de las {@code partidas} vienen de la Muestra Apex
 */
record Conteo(int partidas, int victorias, int muestra) {

    static final Conteo CERO = new Conteo(0, 0);

    Conteo(int partidas, int victorias) {
        this(partidas, victorias, 0);
    }
}
