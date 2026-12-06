package com.genlol.api.web;

/** Un parámetro de la petición no es válido (→ 400). El mensaje es apto para el usuario. */
public class ParametroInvalidoException extends RuntimeException {

    public ParametroInvalidoException(String mensaje) {
        super(mensaje);
    }
}
