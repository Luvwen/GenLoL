package com.genlol.api.estilo;

/**
 * Un rasgo que quedó como Fortaleza o Punto débil.
 *
 * @param valor                el valor del Participante
 * @param media                la media de su personaje y Rol
 * @param diferenciaPorcentual diferencia relativa en %, ya orientada (positiva = mejor; en "muere
 *                             poco", morir menos que la media da positivo)
 * @param muestra              cuántas Partidas con valor forman la media
 */
public record RasgoClasificado(Rasgo rasgo, double valor, double media, double diferenciaPorcentual, long muestra) {
}
