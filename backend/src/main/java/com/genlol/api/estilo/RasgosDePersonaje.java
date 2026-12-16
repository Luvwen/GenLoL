package com.genlol.api.estilo;

import java.util.List;

/**
 * Rasgos de un jugador con un personaje (KAN-32), sobre todas sus Partidas de Solo/Duo y Flex de la temporada en curso.
 *
 * @param estado         {@link Estado#OK} (hay al menos una Partida usable) o
 *                       {@link Estado#DATOS_INSUFICIENTES} (ninguna Partida de Solo/Duo o Flex con él
 *                       en la temporada, o ninguna con media comparable); con datos insuficientes no se
 *                       informa Rol ni cantidad de Partidas
 * @param rol            el Rol si todas las Partidas usadas son del mismo; null si son de Roles distintos
 * @param partidasUsadas Partidas consideradas (sin tope)
 */
public record RasgosDePersonaje(Estado estado, String rol, int partidasUsadas, List<RasgoClasificado> fortalezas,
        List<RasgoClasificado> puntosDebiles) {

    public enum Estado { OK, DATOS_INSUFICIENTES }

    public static final RasgosDePersonaje INSUFICIENTES =
            new RasgosDePersonaje(Estado.DATOS_INSUFICIENTES, null, 0, List.of(), List.of());
}
