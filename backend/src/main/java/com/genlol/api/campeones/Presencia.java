package com.genlol.api.campeones;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.genlol.api.modelo.Rol;

/**
 * Cuánto se elige y cuánto se banea un campeón (KAN-114). Los porcentajes van de 0 a 100 con un decimal.
 *
 * @param pickRate                en el Rol aplicado; nulo con base 0
 * @param basePickRate            Partidas o, con filtro de tier, participaciones de ese tier; nulo si no se pudo leer
 * @param banRate                 en cualquier Rol; nulo si no se informa, y {@code motivoSinBanRate} dice por qué
 * @param partidasConBaneo        nulo con filtro de tier
 * @param partidasConDatoDeBaneos base del ban rate; nulo con filtro de tier
 */
record Presencia(BigDecimal pickRate, Integer basePickRate, BigDecimal banRate, Integer partidasConBaneo,
        Integer partidasConDatoDeBaneos, MotivoSinBanRate motivoSinBanRate) {

    enum MotivoSinBanRate { SIN_DATOS, FILTRO_DE_RANGO, NO_DISPONIBLE }

    /** El agregado falló o superó el tope: el resto de la respuesta sale igual. */
    static final Presencia NO_DISPONIBLE =
            new Presencia(null, null, null, null, null, MotivoSinBanRate.NO_DISPONIBLE);

    private static final int JUGADORES = 10;
    private static final BigDecimal CIEN = BigDecimal.valueOf(1000, 1);

    static Presencia de(int campeonId, Rol rol, Universo universo) {
        int elegido = universo.elegido(campeonId, rol);
        if (universo.porTier()) {
            // Por 10: la escala es la de "una de cada tantas Partidas", como sin filtro. Con pocas participaciones
            // en el tier la cuenta puede pasar de 100 (1 de 3 daría 333): se limita.
            BigDecimal pickRate = porcentaje((long) elegido * JUGADORES, universo.base());
            return new Presencia(pickRate == null ? null : pickRate.min(CIEN), universo.base(), null, null, null,
                    MotivoSinBanRate.FILTRO_DE_RANGO);
        }
        int baneado = universo.baneado(campeonId);
        BigDecimal banRate = porcentaje(baneado, universo.conDatoDeBaneos());
        return new Presencia(porcentaje(elegido, universo.base()), universo.base(), banRate, baneado,
                universo.conDatoDeBaneos(), banRate == null ? MotivoSinBanRate.SIN_DATOS : null);
    }

    /** Un decimal, HALF_UP; nulo con total 0. */
    private static BigDecimal porcentaje(long parte, int total) {
        return total == 0 ? null
                : BigDecimal.valueOf(parte * 100).divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
    }
}
