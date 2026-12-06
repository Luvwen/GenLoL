package com.genlol.api.lectura;

/** Por qué un Participante tiene, o no, Nota en una Partida. */
public enum EstadoNota {
    /** Tiene Nota y Puesto. */
    EVALUADA,
    /** Abandonó: sin Nota, con Puesto (último). */
    ABANDONO,
    /** La Partida terminó por Remake: nunca lleva Nota. */
    REMAKE,
    /** La cola no lleva Nota (ARAM, Arena...). */
    COLA_NO_EVALUABLE,
    /** Debería tener Nota pero todavía no se calculó con la versión de lectura. */
    PENDIENTE;

    static EstadoNota de(boolean remake, boolean colaEvaluable, boolean abandono, boolean evaluado) {
        if (remake) {
            return REMAKE;
        }
        if (!colaEvaluable) {
            return COLA_NO_EVALUABLE;
        }
        if (!evaluado) {
            return PENDIENTE;
        }
        return abandono ? ABANDONO : EVALUADA;
    }
}
