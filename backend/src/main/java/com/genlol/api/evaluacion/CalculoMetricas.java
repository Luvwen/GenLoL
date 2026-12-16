package com.genlol.api.evaluacion;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Valor crudo de cada Métrica de la Nota por Participante. Es la única definición de las fórmulas:
 * la usan el {@link MotorDeEvaluacion} y los benchmarks por tier y Rol (KAN-81).
 */
public final class CalculoMetricas {

    private CalculoMetricas() {
    }

    /** Valor de cada Métrica por Participante. Ninguna división puede dar NaN ni infinito. */
    public static Map<Long, Map<Metrica, Double>> valores(List<DatosPartida.Participante> todos, int duracionSegundos) {
        double minutos = Math.max(duracionSegundos, 1) / 60.0;
        Map<Short, Integer> killsPorEquipo = new HashMap<>();
        Map<Short, Long> danoPorEquipo = new HashMap<>();
        for (DatosPartida.Participante p : todos) {
            killsPorEquipo.merge(p.equipo(), p.asesinatos(), Integer::sum);
            danoPorEquipo.merge(p.equipo(), (long) p.danoCampeones(), Long::sum);
        }
        Map<Long, Map<Metrica, Double>> valores = new HashMap<>();
        for (DatosPartida.Participante p : todos) {
            Map<Metrica, Double> v = new EnumMap<>(Metrica.class);
            v.put(Metrica.KDA, (p.asesinatos() + p.asistencias()) / (double) Math.max(p.muertes(), 1));
            v.put(Metrica.PARTICIPACION_KILLS, dividir(p.asesinatos() + p.asistencias(), killsPorEquipo.get(p.equipo())));
            v.put(Metrica.PORCENTAJE_DANO, dividir(p.danoCampeones(), danoPorEquipo.get(p.equipo())));
            v.put(Metrica.ORO_POR_MINUTO, p.oro() / minutos);
            v.put(Metrica.CS_POR_MINUTO, p.cs() / minutos);
            v.put(Metrica.VISION, (double) p.puntajeVision());
            v.put(Metrica.OBJETIVOS, (double) p.danoObjetivos());
            valores.put(p.id(), v);
        }
        return valores;
    }

    private static double dividir(double a, double b) {
        return b <= 0 ? 0 : Math.min(a / b, 1);
    }
}
