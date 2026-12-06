package com.genlol.api.evaluacion;

/**
 * Versión de la Fórmula con la que se muestran las Notas: la recalculada más reciente (KAN-19).
 * Mientras se recalcula una versión nueva, sigue siendo la anterior; así una lectura nunca mezcla
 * Notas de dos versiones.
 */
public final class VersionDeLectura {

    /** Subconsulta escalar con el id de la versión de lectura (vacía si ninguna terminó). */
    public static final String SQL = """
            SELECT id FROM formula_version WHERE recalculada_en IS NOT NULL
             ORDER BY recalculada_en DESC, id DESC LIMIT 1""";

    private VersionDeLectura() {
    }
}
