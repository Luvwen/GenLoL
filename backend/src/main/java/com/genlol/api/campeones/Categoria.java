package com.genlol.api.campeones;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Map;
import java.util.function.ToIntFunction;

import com.genlol.api.modelo.Rol;

/**
 * Cómo queda un campeón frente a los demás de su Rol (KAN-115, ADR 0009): percentiles de winrate ajustado, pick rate
 * y ban rate, ponderados. Se compara con los campeones que llegan a {@value #PARTIDAS_MINIMAS} Partidas en el Rol, con
 * los mismos filtros. Pesos, cortes y mínimos son fijos. Puro.
 *
 * @param letra               nula si hay {@code motivo}
 * @param puntaje             de 0 a 100 con un decimal; nulo si hay {@code motivo}
 * @param campeonesComparados cuántos llegan al mínimo de Partidas, incluido él si llega; nulo si no se pudo calcular
 * @param usaBanRate          false con filtro de tier o con menos de {@value #BANEOS_MINIMOS} Partidas con dato
 */
record Categoria(Letra letra, BigDecimal puntaje, Integer campeonesComparados, boolean usaBanRate, Motivo motivo) {

    enum Letra {
        S(80), A(65), B(45), C(30), D(0);

        private final BigDecimal desde;

        Letra(int desde) {
            this.desde = BigDecimal.valueOf(desde);
        }

        static Letra de(BigDecimal puntaje) {
            for (Letra letra : values()) {
                if (puntaje.compareTo(letra.desde) >= 0) {
                    return letra;
                }
            }
            return D;
        }
    }

    enum Motivo { MUESTRA_INSUFICIENTE, POCOS_COMPARABLES, NO_DISPONIBLE }

    static final int PARTIDAS_MINIMAS = 20;
    static final int COMPARABLES_MINIMOS = 10;
    static final int BANEOS_MINIMOS = 100;

    /** Partidas imaginarias al 50 % que se suman a cada campeón: acercan al medio las muestras chicas. */
    private static final int PARTIDAS_DE_AJUSTE = 20;

    static final Categoria NO_DISPONIBLE = new Categoria(null, null, null, false, Motivo.NO_DISPONIBLE);

    /** En milésimos. Sin ban rate, winrate y pick rate conservan su proporción de 50 a 30. */
    private record Pesos(int winrate, int pickRate, int banRate) {
        private static final Pesos CON_BANEOS = new Pesos(500, 300, 200);
        private static final Pesos SIN_BANEOS = new Pesos(625, 375, 0);
    }

    static Categoria de(int campeonId, Rol rol, Universo universo) {
        boolean usaBanRate = !universo.porTier() && universo.conDatoDeBaneos() >= BANEOS_MINIMOS;
        // Sin Rol aplicado no hay Partidas ni con quién comparar.
        Map<Integer, Conteo> comparables = rol == null ? Map.of() : universo.conPartidas(rol, PARTIDAS_MINIMAS);
        int cantidad = comparables.size();
        Conteo propio = comparables.get(campeonId);
        if (propio == null) {
            return new Categoria(null, null, cantidad, usaBanRate, Motivo.MUESTRA_INSUFICIENTE);
        }
        if (cantidad < COMPARABLES_MINIMOS) {
            return new Categoria(null, null, cantidad, usaBanRate, Motivo.POCOS_COMPARABLES);
        }
        Pesos pesos = usaBanRate ? Pesos.CON_BANEOS : Pesos.SIN_BANEOS;
        long puntos = pesos.winrate() * mediosPuestos(comparables.values(), c -> compararWinrate(c, propio))
                + pesos.pickRate() * mediosPuestos(comparables.values(),
                        c -> Integer.compare(c.partidas(), propio.partidas()))
                + pesos.banRate() * mediosPuestos(comparables.keySet(),
                        id -> Integer.compare(universo.baneado(id), universo.baneado(campeonId)));
        // Percentil = 100 x medios puestos / (2 x los demás); los pesos van en milésimos. Una sola división, al final.
        BigDecimal puntaje = BigDecimal.valueOf(puntos).divide(BigDecimal.valueOf(20L * (cantidad - 1)), 1,
                RoundingMode.HALF_UP);
        // La letra sale del puntaje que se muestra: un 79,96 se ve como 80,0 y es S.
        return new Categoria(Letra.de(puntaje), puntaje, cantidad, usaBanRate, null);
    }

    /** Dos por cada uno que queda por debajo y uno por cada empatado, sin contarse a sí mismo. */
    private static <T> long mediosPuestos(Collection<T> todos, ToIntFunction<T> comparacion) {
        long debajo = 0;
        long iguales = -1;
        for (T otro : todos) {
            int resultado = comparacion.applyAsInt(otro);
            if (resultado < 0) {
                debajo++;
            } else if (resultado == 0) {
                iguales++;
            }
        }
        return 2 * debajo + iguales;
    }

    /** Compara (victorias + 10) / (partidas + 20) sin dividir: los empates son exactos. */
    private static int compararWinrate(Conteo uno, Conteo otro) {
        return Long.compare((uno.victorias() + PARTIDAS_DE_AJUSTE / 2L) * (otro.partidas() + PARTIDAS_DE_AJUSTE),
                (otro.victorias() + PARTIDAS_DE_AJUSTE / 2L) * (uno.partidas() + PARTIDAS_DE_AJUSTE));
    }
}
