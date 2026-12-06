package com.genlol.api.evaluacion;

import java.util.List;

/** Lo que la Fórmula necesita de una Partida guardada. */
public record DatosPartida(long partidaId, boolean colaEvaluable, boolean remake, int duracionSegundos,
        List<Participante> participantes) {

    /**
     * @param rol            teamPosition (TOP, JUNGLE, MIDDLE, BOTTOM, UTILITY) o null si Riot no lo informó
     * @param segundoSalida  cuándo se fue quien abandonó (null si no abandonó o no se sabe)
     */
    public record Participante(long id, short equipo, String rol, boolean abandono, Integer segundoSalida,
            int asesinatos, int muertes, int asistencias, int cs, int oro, int danoCampeones, int puntajeVision,
            int danoObjetivos) {
    }
}
