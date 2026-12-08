package com.genlol.api.estilo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Clasifica los rasgos de un Participante contra la media de su personaje y Rol (KAN-29). Puro,
 * sin base de datos.
 *
 * <ul>
 *   <li>Muestra mínima: {@value #MUESTRA_MINIMA} Partidas con valor; si no, el rasgo no se muestra.</li>
 *   <li>Media 0 o menor que la mínima del rasgo: se omite (sin divisiones por cero ni NaN).</li>
 *   <li>Diferencia relativa = (valor − media) / media, con el signo invertido en "muere poco".
 *       Fortaleza desde +30 %, Punto débil desde −30 %; justo en ±30 % entra.</li>
 *   <li>Sin ningún rasgo comparable: {@link RasgosDeEstilo#NINGUNO} (estado SIN_DATOS).</li>
 *   <li>Hasta 3 por lado, de mayor a menor diferencia; empate por orden del rasgo (estable).</li>
 * </ul>
 */
final class Clasificador {

    static final int MUESTRA_MINIMA = 10;
    static final double UMBRAL = 0.30;
    static final int TOPE_POR_LADO = 3;
    /** Tolerancia para que el borde exacto (p. ej. 13 contra 10) cuente aunque la división no sea exacta. */
    private static final double EPSILON = 1e-9;

    private Clasificador() {
    }

    /** Suma y cantidad acumuladas de un rasgo para un personaje y Rol. */
    record Media(double suma, long cantidad) {
        double valor() {
            return suma / cantidad;
        }
    }

    static RasgosDeEstilo clasificar(Map<Rasgo, Double> valores, Map<Rasgo, Media> medias) {
        List<RasgoClasificado> fortalezas = new ArrayList<>();
        List<RasgoClasificado> debiles = new ArrayList<>();
        int comparados = 0;
        for (Rasgo rasgo : Rasgo.values()) {
            Double valor = valores.get(rasgo);
            Media media = medias.get(rasgo);
            if (valor == null || !Double.isFinite(valor) || media == null || media.cantidad() < MUESTRA_MINIMA) {
                continue;
            }
            double referencia = media.valor();
            if (!Double.isFinite(referencia) || referencia <= 0 || referencia < rasgo.mediaMinima()) {
                continue;
            }
            comparados++;
            double diferencia = (valor - referencia) / referencia;
            if (rasgo.menorEsMejor()) {
                diferencia = -diferencia;
            }
            var clasificado = new RasgoClasificado(rasgo, valor, referencia, diferencia * 100, media.cantidad());
            if (diferencia >= UMBRAL - EPSILON) {
                fortalezas.add(clasificado);
            } else if (diferencia <= -UMBRAL + EPSILON) {
                debiles.add(clasificado);
            }
        }
        if (comparados == 0) {
            return RasgosDeEstilo.NINGUNO;
        }
        return new RasgosDeEstilo(RasgosDeEstilo.Estado.CLASIFICADO, mejores(fortalezas), mejores(debiles));
    }

    /** Los de mayor diferencia absoluta; a igual diferencia, el orden de {@link Rasgo}. */
    private static List<RasgoClasificado> mejores(List<RasgoClasificado> lista) {
        return lista.stream()
                .sorted(Comparator.comparingDouble((RasgoClasificado r) -> -Math.abs(r.diferenciaPorcentual()))
                        .thenComparing(RasgoClasificado::rasgo))
                .limit(TOPE_POR_LADO)
                .toList();
    }
}
