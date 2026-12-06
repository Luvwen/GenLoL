package com.genlol.api.estilo;

import java.util.List;

/** Fortalezas y Puntos débiles de un Participante: hasta 3 por lado, nunca un rasgo en los dos. */
public record RasgosDeEstilo(List<RasgoClasificado> fortalezas, List<RasgoClasificado> puntosDebiles) {

    public static final RasgosDeEstilo NINGUNO = new RasgosDeEstilo(List.of(), List.of());
}
