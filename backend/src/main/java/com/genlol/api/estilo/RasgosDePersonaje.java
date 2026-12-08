package com.genlol.api.estilo;

import java.util.List;

/**
 * Rasgos de un jugador con un personaje (KAN-32), sobre sus últimas Partidas en el Rol que más jugó.
 *
 * @param estado         {@link Estado#OK} o {@link Estado#DATOS_INSUFICIENTES}; con datos
 *                       insuficientes no se informa Rol ni cantidad de Partidas, para que la
 *                       respuesta no diga cuánto jugó
 * @param partidasUsadas Partidas que entraron en el promedio (como mucho 20)
 */
public record RasgosDePersonaje(Estado estado, String rol, int partidasUsadas, List<RasgoClasificado> fortalezas,
        List<RasgoClasificado> puntosDebiles) {

    public enum Estado { OK, DATOS_INSUFICIENTES }

    public static final RasgosDePersonaje INSUFICIENTES =
            new RasgosDePersonaje(Estado.DATOS_INSUFICIENTES, null, 0, List.of(), List.of());
}
