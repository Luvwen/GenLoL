package com.genlol.api.ingesta;

/** Acceso a {@link PartidasDePrueba} desde tests de otros paquetes. */
public final class PartidasDePruebaPublicas {

    private PartidasDePruebaPublicas() {
    }

    public static String jsonVariado(String id, String puuidBuscado, int cola, int abandona) {
        return PartidasDePrueba.jsonVariado(id, puuidBuscado, cola, abandona);
    }

    /** Cronología de {@link #jsonCompleto}: compras, una venta, una compra deshecha y dos habilidades (KAN-69). */
    public static String cronologia(String id, String puuidBuscado) {
        return PartidasDePrueba.cronologia(id, puuidBuscado, PartidasDePrueba.EVENTOS);
    }

    /** Partida de diez con ítems, hechizos, runas, nivel e info.teams (KAN-45). */
    public static String jsonCompleto(String id, String puuidBuscado) {
        return PartidasDePrueba.jsonCompleto(id, puuidBuscado, null, PartidasDePrueba.EQUIPOS);
    }
}
