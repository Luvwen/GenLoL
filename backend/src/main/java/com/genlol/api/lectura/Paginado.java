package com.genlol.api.lectura;

import com.genlol.api.web.ParametroInvalidoException;

/** Página pedida, validada: tamaño acotado para que nadie pida el historial entero de una vez. */
record Paginado(int pagina, int tamano) {

    static final int TAMANO_POR_DEFECTO = 20;
    /** Tope de 20 (KAN-46): limita cuántos Riot IDs de otros jugadores expone una página. */
    static final int TAMANO_MAXIMO = 20;
    static final int PAGINA_MAXIMA = 500;

    Paginado {
        if (pagina < 0 || pagina > PAGINA_MAXIMA) {
            throw new ParametroInvalidoException("La página debe estar entre 0 y " + PAGINA_MAXIMA);
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw new ParametroInvalidoException("El tamaño debe estar entre 1 y " + TAMANO_MAXIMO);
        }
    }

    static Paginado primera() {
        return new Paginado(0, TAMANO_POR_DEFECTO);
    }

    int desde() {
        return pagina * tamano;
    }
}
