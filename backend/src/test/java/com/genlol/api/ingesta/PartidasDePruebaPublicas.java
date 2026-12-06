package com.genlol.api.ingesta;

/** Acceso a {@link PartidasDePrueba} desde tests de otros paquetes. */
public final class PartidasDePruebaPublicas {

    private PartidasDePruebaPublicas() {
    }

    public static String jsonVariado(String id, String puuidBuscado, int cola, int abandona) {
        return PartidasDePrueba.jsonVariado(id, puuidBuscado, cola, abandona);
    }
}
