package com.genlol.api.evaluacion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fórmula de la Nota 0–10 y regla del Puesto (KAN-16, KAN-17). Puro: sin base ni reloj, así que la
 * misma Partida con la misma Fórmula da siempre lo mismo.
 *
 * <p><b>Nota</b>: cada Métrica se compara contra el promedio de los Participantes evaluados (los
 * que no abandonaron): {@code puntaje = min(valor / promedio, 2) / 2}. El promedio vale 0,5, el
 * doble o más vale 1 y 0 vale 0. Si el promedio es 0 (nadie sumó en esa Métrica), vale 0,5 para
 * todos. La Nota es {@code 10 × Σ peso × puntaje}, redondeada a 2 decimales, pasada por la
 * {@link Curva} de la Fórmula (KAN-67).
 *
 * <p><b>Puesto</b>: los evaluados por Nota descendente, antes de la curva (desempate: mayor % de daño, luego menor id
 * de Participante); después los Abandonos, sin Nota, y entre ellos quien se fue antes queda más
 * abajo (sin dato de salida, último).
 *
 * <p>Remake o cola no evaluable: no hay Evaluación.
 */
public final class MotorDeEvaluacion {

    /**
     * Nota, Puesto y Desglose de un Participante. Para quien abandonó, {@code nota} es null y el
     * Desglose está vacío (sin Nota no hay Desglose).
     */
    public record Evaluacion(long participanteId, BigDecimal nota, int puesto, Map<Metrica, Desglose> desglose) {

        public Evaluacion {
            // EnumMap: el Desglose se recorre siempre en el orden de las Métricas.
            desglose = desglose.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(desglose));
        }
    }

    /**
     * Una Métrica del Desglose (KAN-18): el valor del jugador y la referencia, que es el promedio
     * de los otros evaluados de la Partida (0 si no hay otros). Valores finitos y acotados a lo que
     * entra en {@code numeric(12,4)}.
     */
    public record Desglose(BigDecimal valor, BigDecimal referencia) {
    }

    /** Máximo que entra en {@code desglose.valor/referencia numeric(12,4)}. */
    private static final double MAXIMO_GUARDABLE = 99_999_999.9999;

    private static final double TOPE_RELATIVO = 2.0;
    private static final double NEUTRO = 0.5;

    private MotorDeEvaluacion() {
    }

    public static List<Evaluacion> evaluar(DatosPartida partida, Formula formula) {
        if (!partida.colaEvaluable() || partida.remake() || partida.participantes().isEmpty()) {
            return List.of();
        }
        // Orden fijo de entrada: las sumas en double no dependen del orden en que llegan.
        List<DatosPartida.Participante> todos = partida.participantes().stream()
                .sorted(Comparator.comparingLong(DatosPartida.Participante::id)).toList();
        Map<Long, Map<Metrica, Double>> valores = valores(todos, partida.duracionSegundos());
        List<DatosPartida.Participante> evaluados = todos.stream().filter(p -> !p.abandono()).toList();

        Map<Metrica, Double> promedios = new EnumMap<>(Metrica.class);
        for (Metrica m : Metrica.values()) {
            promedios.put(m, evaluados.stream().mapToDouble(p -> valores.get(p.id()).get(m)).average().orElse(0));
        }

        Map<Long, BigDecimal> notas = new HashMap<>();
        for (DatosPartida.Participante p : evaluados) {
            Map<Metrica, Double> pesos = formula.pesos(p.rol());
            double suma = 0;
            for (Metrica m : Metrica.values()) {
                suma += pesos.getOrDefault(m, 0.0) / 100.0 * puntaje(valores.get(p.id()).get(m), promedios.get(m));
            }
            notas.put(p.id(), acotar(BigDecimal.valueOf(10 * suma).setScale(2, RoundingMode.HALF_UP)));
        }

        Comparator<DatosPartida.Participante> porNota = Comparator
                .comparing((DatosPartida.Participante p) -> notas.get(p.id()), Comparator.reverseOrder())
                .thenComparing(p -> valores.get(p.id()).get(Metrica.PORCENTAJE_DANO), Comparator.reverseOrder())
                .thenComparingLong(DatosPartida.Participante::id);
        Comparator<DatosPartida.Participante> porSalida = Comparator
                .comparingInt((DatosPartida.Participante p) -> p.segundoSalida() == null ? -1 : p.segundoSalida())
                .reversed()
                .thenComparingLong(DatosPartida.Participante::id);

        List<DatosPartida.Participante> orden = new ArrayList<>(evaluados);
        orden.sort(porNota);
        todos.stream().filter(DatosPartida.Participante::abandono).sorted(porSalida).forEach(orden::add);

        Map<Metrica, Double> sumas = new EnumMap<>(Metrica.class);
        for (Metrica m : Metrica.values()) {
            sumas.put(m, evaluados.stream().mapToDouble(p -> valores.get(p.id()).get(m)).sum());
        }

        List<Evaluacion> resultado = new ArrayList<>();
        for (int i = 0; i < orden.size(); i++) {
            DatosPartida.Participante p = orden.get(i);
            Map<Metrica, Desglose> desglose = p.abandono() ? Map.of() : desglose(valores.get(p.id()), sumas, evaluados.size());
            // La curva va después del orden: dos Notas que redondea a lo mismo conservan su Puesto.
            BigDecimal nota = p.abandono() ? null : formula.curva().aplicar(notas.get(p.id()));
            resultado.add(new Evaluacion(p.id(), nota, i + 1, desglose));
        }
        return List.copyOf(resultado);
    }

    /** Valor del jugador vs promedio de los otros evaluados, por Métrica. */
    private static Map<Metrica, Desglose> desglose(Map<Metrica, Double> propios, Map<Metrica, Double> sumas, int evaluados) {
        Map<Metrica, Desglose> desglose = new EnumMap<>(Metrica.class);
        for (Metrica m : Metrica.values()) {
            double valor = propios.get(m);
            double referencia = evaluados > 1 ? (sumas.get(m) - valor) / (evaluados - 1) : 0;
            desglose.put(m, new Desglose(guardable(valor), guardable(referencia)));
        }
        return desglose;
    }

    private static BigDecimal guardable(double valor) {
        double acotado = Double.isFinite(valor) ? Math.max(0, Math.min(valor, MAXIMO_GUARDABLE)) : 0;
        return BigDecimal.valueOf(acotado).setScale(4, RoundingMode.HALF_UP);
    }

    /** Valor crudo de cada Métrica por Participante. Ninguna división puede dar NaN ni infinito. */
    private static Map<Long, Map<Metrica, Double>> valores(List<DatosPartida.Participante> todos, int duracionSegundos) {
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

    static double puntaje(double valor, double promedio) {
        if (promedio <= 0) {
            return NEUTRO;
        }
        return Math.min(valor / promedio, TOPE_RELATIVO) / TOPE_RELATIVO;
    }

    private static double dividir(double a, double b) {
        return b <= 0 ? 0 : Math.min(a / b, 1);
    }

    private static BigDecimal acotar(BigDecimal nota) {
        return nota.max(BigDecimal.ZERO).min(BigDecimal.TEN.setScale(2));
    }
}
