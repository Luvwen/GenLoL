package com.genlol.api.lectura;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Métricas de una fila del historial que se calculan al leer (KAN-46). Ninguna divide por cero. */
final class CalculosFila {

    private CalculosFila() {
    }

    /** CS por minuto con un decimal; null si la Partida no tiene duración. */
    static BigDecimal csPorMinuto(int cs, int duracionSegundos) {
        if (duracionSegundos <= 0) {
            return null;
        }
        return BigDecimal.valueOf(cs * 60L).divide(BigDecimal.valueOf(duracionSegundos), 1, RoundingMode.HALF_UP);
    }

    /**
     * Participación en kills, en porcentaje con un decimal: (kills + asistencias) / kills del equipo.
     * Null si el equipo no hizo kills. Tope 100 (Riot a veces cuenta de más).
     */
    static BigDecimal participacionKills(int asesinatos, int asistencias, int killsEquipo) {
        if (killsEquipo <= 0) {
            return null;
        }
        BigDecimal kp = BigDecimal.valueOf(100L * (asesinatos + asistencias))
                .divide(BigDecimal.valueOf(killsEquipo), 1, RoundingMode.HALF_UP);
        return kp.min(BigDecimal.valueOf(100).setScale(1));
    }
}
