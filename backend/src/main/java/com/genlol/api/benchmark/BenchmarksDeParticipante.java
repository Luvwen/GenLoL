package com.genlol.api.benchmark;

import com.genlol.api.evaluacion.Metrica;
import java.util.Map;

/**
 * Benchmarks que acompañan a un Participante en el detalle de Partida (KAN-87).
 *
 * @param tier      tier del Participante en esa Partida; null si no se conoce (el promedio es el del Rol)
 * @param porMetrica promedio por Métrica; una Métrica sin datos del Rol no figura
 */
public record BenchmarksDeParticipante(Tier tier, Map<Metrica, Benchmark> porMetrica) {
}
