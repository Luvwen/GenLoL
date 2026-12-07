package com.genlol.api.lectura;

import java.util.Set;
import java.util.regex.Pattern;

import com.genlol.api.web.ParametroInvalidoException;

/**
 * Filtros del historial (KAN-46), combinables y validados con listas cerradas: el SQL solo agrega
 * condiciones fijas con parámetros, nunca texto que llegue en el pedido. Un valor inválido da 400.
 *
 * @param cola    una de las pestañas del historial; null = todas
 * @param campeon id de campeón; null = todos
 * @param rol     uno de los Roles de Riot; null = todos
 */
record FiltrosHistorial(Integer cola, Integer campeon, String rol) {

    static final FiltrosHistorial NINGUNO = new FiltrosHistorial(null, null, null);
    static final Set<String> ROLES = Set.of("TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY");
    private static final Pattern CAMPEON = Pattern.compile("[1-9][0-9]{0,5}");

    static FiltrosHistorial de(String cola, String campeon, String rol) {
        Integer idCampeon = null;
        if (campeon != null && !campeon.isEmpty()) {
            if (!CAMPEON.matcher(campeon).matches()) {
                throw new ParametroInvalidoException("Personaje inválido");
            }
            idCampeon = Integer.parseInt(campeon);
        }
        String codigoRol = null;
        if (rol != null && !rol.isEmpty()) {
            if (!ROLES.contains(rol)) {
                throw new ParametroInvalidoException("Rol inválido");
            }
            codigoRol = rol;
        }
        return new FiltrosHistorial(FiltrosResumen.colaResumen(cola), idCampeon, codigoRol);
    }
}
