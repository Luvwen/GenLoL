package com.genlol.api.estilo;

/**
 * Los 7 rasgos de estilo v1. El código coincide con la tabla {@code rasgo} y la columna con
 * {@code participante} (V8). Nombres fijos: nunca se arma SQL con datos de afuera.
 */
public enum Rasgo {
    CS_10("rasgo_cs_10", false, 1.0),
    PRESION_TEMPRANA("rasgo_presion_temprana", false, 0.1),
    VISION_COLOCADA("rasgo_vision_colocada", false, 0.05),
    VISION_NEGADA("rasgo_vision_negada", false, 0.02),
    PARTICIPACION_KILLS("rasgo_participacion_kills", false, 0.05),
    KILLS_BAJO_TORRE("rasgo_kills_bajo_torre", false, 0.005),
    /** "Muere poco": menos muertes por minuto es mejor, así que la diferencia se invierte. */
    MUERTES("rasgo_muertes", true, 0.02);

    private final String columna;
    private final boolean menorEsMejor;
    private final double mediaMinima;

    Rasgo(String columna, boolean menorEsMejor, double mediaMinima) {
        this.columna = columna;
        this.menorEsMejor = menorEsMejor;
        this.mediaMinima = mediaMinima;
    }

    /** Columna de {@code participante} con el valor del rasgo. */
    public String columna() {
        return columna;
    }

    public boolean menorEsMejor() {
        return menorEsMejor;
    }

    /** Debajo de esta media el rasgo se omite: la diferencia relativa no tendría sentido. */
    public double mediaMinima() {
        return mediaMinima;
    }
}
