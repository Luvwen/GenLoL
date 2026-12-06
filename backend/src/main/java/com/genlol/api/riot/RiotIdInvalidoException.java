package com.genlol.api.riot;

/** El texto ingresado no es un Riot ID válido. El mensaje es apto para mostrar al usuario. */
public class RiotIdInvalidoException extends IllegalArgumentException {

    public RiotIdInvalidoException(String mensaje) {
        super(mensaje);
    }
}
