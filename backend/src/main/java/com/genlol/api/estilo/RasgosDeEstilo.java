package com.genlol.api.estilo;

import java.util.List;

/**
 * Fortalezas y Puntos débiles de un Participante: hasta 3 por lado, nunca un rasgo en los dos.
 *
 * @param estado {@link Estado#CLASIFICADO} si al menos un rasgo se pudo comparar con su media (las
 *               listas pueden quedar vacías: ninguno se aleja ±30 %); {@link Estado#SIN_DATOS} si no
 *               hay con qué comparar (no clasificable, sin valores o medias con poca muestra)
 */
public record RasgosDeEstilo(Estado estado, List<RasgoClasificado> fortalezas, List<RasgoClasificado> puntosDebiles) {

    public enum Estado { CLASIFICADO, SIN_DATOS }

    public static final RasgosDeEstilo NINGUNO = new RasgosDeEstilo(Estado.SIN_DATOS, List.of(), List.of());
}
