package com.genlol.api.lectura;

import java.util.Set;
import java.util.regex.Pattern;

import com.genlol.api.web.ParametroInvalidoException;

/**
 * Parámetros de los resúmenes del Perfil (KAN-40), validados con listas cerradas: nada de lo que
 * llega se usa para armar SQL, y un valor fuera de rango da 400 en lugar de ajustarse en silencio.
 */
final class FiltrosResumen {

    /** Colas por las que se pueden filtrar los resúmenes (las pestañas del historial). */
    static final Set<Integer> COLAS_RESUMEN = Set.of(400, 420, 440, 450, 490);
    /** Colas con rango (League-v4): Solo/Duo y Flex. */
    static final Set<Integer> COLAS_RANGO = Set.of(420, 440);
    static final int COLA_RANGO_POR_DEFECTO = 420;
    static final int DIAS_POR_DEFECTO = 30;
    /** Períodos del gráfico de LP (KAN-77): 24 h, 7 d y 30 d. */
    static final Set<Integer> DIAS_PERMITIDOS = Set.of(1, 7, 30);

    private static final Pattern NUMERO = Pattern.compile("[1-9][0-9]{0,3}");

    private FiltrosResumen() {
    }

    /** Cola de los resúmenes; sin valor = todas. */
    static Integer colaResumen(String valor) {
        if (valor == null || valor.isEmpty()) {
            return null;
        }
        return cola(valor, COLAS_RESUMEN);
    }

    /** Cola de la serie de LP; sin valor = Solo/Duo. */
    static int colaRango(String valor) {
        if (valor == null || valor.isEmpty()) {
            return COLA_RANGO_POR_DEFECTO;
        }
        return cola(valor, COLAS_RANGO);
    }

    static int dias(int dias) {
        if (!DIAS_PERMITIDOS.contains(dias)) {
            throw new ParametroInvalidoException("Los días deben ser 1, 7 o 30");
        }
        return dias;
    }

    private static int cola(String valor, Set<Integer> permitidas) {
        if (!NUMERO.matcher(valor).matches() || !permitidas.contains(Integer.parseInt(valor))) {
            throw new ParametroInvalidoException("Cola inválida");
        }
        return Integer.parseInt(valor);
    }
}
