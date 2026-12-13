package com.genlol.api.evaluacion;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Cómo se lleva a la escala final la Nota que sale de los pesos (KAN-67). Es parte de la versión de
 * la Fórmula ({@code formula_version.curva}): v1 es {@code LINEAL} y v2, {@code SUAVE}. Ninguna
 * curva decrece, así que nunca contradice al Puesto.
 */
public enum Curva {

    /** La Nota queda como sale de los pesos. */
    LINEAL {
        @Override
        BigDecimal aplicar(BigDecimal nota) {
            return nota;
        }
    },

    /**
     * Sube las Notas sin amontonarlas en el 10: de 0 a 7,6 crece en proporción hasta 9,7 y el tramo
     * que queda se reparte hasta 10. El promedio de la Partida (5) pasa a 6,38.
     */
    SUAVE {
        @Override
        BigDecimal aplicar(BigDecimal nota) {
            if (nota.compareTo(CODO) <= 0) {
                return nota.multiply(NOTA_EN_CODO).divide(CODO, 2, RoundingMode.HALF_UP);
            }
            BigDecimal resto = nota.subtract(CODO).multiply(BigDecimal.TEN.subtract(NOTA_EN_CODO));
            return NOTA_EN_CODO.add(resto.divide(BigDecimal.TEN.subtract(CODO), 10, RoundingMode.HALF_UP))
                    .setScale(2, RoundingMode.HALF_UP);
        }
    };

    private static final BigDecimal CODO = new BigDecimal("7.6");
    private static final BigDecimal NOTA_EN_CODO = new BigDecimal("9.7");

    /** @param nota entre 0 y 10; el resultado también, a 2 decimales */
    abstract BigDecimal aplicar(BigDecimal nota);
}
