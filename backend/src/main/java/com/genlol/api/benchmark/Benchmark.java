package com.genlol.api.benchmark;

/**
 * Promedio de una Métrica para un Rol.
 *
 * @param promedio promedio de las {@code muestras}
 * @param muestras Participantes que entran en el promedio
 * @param respaldo verdadero si es el promedio global del Rol porque el tier no tiene muestras
 *                 suficientes o no se indicó
 */
public record Benchmark(double promedio, long muestras, boolean respaldo) {
}
