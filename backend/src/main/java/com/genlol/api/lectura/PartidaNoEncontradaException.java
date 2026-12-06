package com.genlol.api.lectura;

/** La Partida pedida no está guardada. */
public class PartidaNoEncontradaException extends RuntimeException {

    public PartidaNoEncontradaException() {
        super("No encontramos esa Partida");
    }
}
