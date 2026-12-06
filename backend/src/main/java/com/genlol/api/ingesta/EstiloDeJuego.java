package com.genlol.api.ingesta;

import com.genlol.api.riot.PartidaRiot;
import tools.jackson.databind.JsonNode;

/**
 * Valores de los 7 rasgos de estilo v1 de un Participante (KAN-28), calculados del detalle
 * Match-v5 sin llamadas extra. Cada valor es null si falta un dato, es inválido o no se puede
 * calcular (Remake, tiempo jugado 0): nunca NaN ni Infinity. No influyen en la Nota.
 *
 * <p>Campos de Riot verificados con respuestas reales en las colas 400, 420 y 440 (ver KAN-28).
 * Solo se leen los de esta lista, con nombres fijos.
 *
 * @param cs10               CS a los 10 min: súbditos de línea + jungla
 *                           ({@code challenges.laneMinionsFirst10Minutes + jungleCsBefore10Minutes})
 * @param presionTemprana    kills + asistencias en los primeros minutos ({@code challenges.takedownsFirstXMinutes})
 * @param visionColocada     wards + control wards colocados por minuto ({@code wardsPlaced + detectorWardsPlaced})
 * @param visionNegada       wards destruidos por minuto ({@code wardsKilled})
 * @param participacionKills fracción de las kills del equipo en las que participó, 0 a 1
 *                           ({@code challenges.killParticipation})
 * @param killsBajoTorre     kills cerca de torre enemiga por minuto ({@code challenges.killsNearEnemyTurret})
 * @param muertes            muertes por minuto (en este rasgo, menos es mejor)
 */
public record EstiloDeJuego(
        Double cs10,
        Double presionTemprana,
        Double visionColocada,
        Double visionNegada,
        Double participacionKills,
        Double killsBajoTorre,
        Double muertes) {

    /** Tope de cualquier conteo crudo de Riot: más que esto es un dato corrupto. */
    static final double TOPE_CONTEO = 10_000;

    static final EstiloDeJuego VACIO = new EstiloDeJuego(null, null, null, null, null, null, null);

    /**
     * @param remake si la Partida terminó en Remake: todo null (unos pocos minutos no describen un estilo)
     */
    static EstiloDeJuego de(PartidaRiot.Participante p, boolean remake) {
        if (remake) {
            return VACIO;
        }
        JsonNode ch = p.challenges();
        Double minutos = p.timePlayed() <= 0 ? null : p.timePlayed() / 60.0;

        Double linea = conteo(ch, "laneMinionsFirst10Minutes");
        Double jungla = conteo(ch, "jungleCsBefore10Minutes");
        Double wards = conteo(p.wardsPlaced());
        Double controles = conteo(p.detectorWardsPlaced());
        return new EstiloDeJuego(
                acotar(suma(linea, jungla), 400),
                acotar(conteo(ch, "takedownsFirstXMinutes"), 60),
                acotar(porMinuto(suma(wards, controles), minutos), 20),
                acotar(porMinuto(conteo(p.wardsKilled()), minutos), 20),
                participacion(numero(ch == null || !ch.isObject() ? null : ch.get("killParticipation"))),
                acotar(porMinuto(conteo(ch, "killsNearEnemyTurret"), minutos), 10),
                acotar(porMinuto((double) p.deaths(), minutos), 10));
    }

    private static Double conteo(JsonNode bloque, String campo) {
        return bloque == null || !bloque.isObject() ? null : conteo(bloque.get(campo));
    }

    private static Double conteo(JsonNode valor) {
        return acotar(numero(valor), TOPE_CONTEO);
    }

    /** Solo números JSON (no strings): un tipo raro queda null en vez de romper la Partida. */
    private static Double numero(JsonNode valor) {
        return valor != null && valor.isNumber() ? valor.asDouble() : null;
    }

    /** Riot a veces da un poco más de 1 por cómo cuenta las kills: hasta 1,05 se lleva a 1. */
    private static Double participacion(Double valor) {
        if (valor != null && valor > 1 && valor <= 1.05) {
            return 1.0;
        }
        return acotar(valor, 1);
    }

    private static Double suma(Double a, Double b) {
        return a == null || b == null ? null : a + b;
    }

    private static Double porMinuto(Double valor, Double minutos) {
        return valor == null || minutos == null ? null : valor / minutos;
    }

    /** Finito, entre 0 y el tope; si no, null. */
    private static Double acotar(Double valor, double tope) {
        return valor == null || !Double.isFinite(valor) || valor < 0 || valor > tope ? null : valor;
    }
}
