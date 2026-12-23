package com.genlol.api.campeones;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Los componentes directos, con repetidos, de cada ítem completo y de sus componentes (KAN-118). Puro. Solo guarda
 * recetas revisadas: recorrer la de un completo hasta el fondo nunca pasa de los topes.
 */
record Recetas(Map<Integer, List<Integer>> directos) {

    static final Recetas NINGUNA = new Recetas(Map.of());

    /** Con más niveles o más componentes en total, la receta no se usa: el catálogo es externo. */
    static final int MAXIMA_PROFUNDIDAD = 8;
    static final int MAXIMO_COMPONENTES = 64;

    /**
     * Deja afuera al completo con una receta anómala: con un ciclo, con un componente de {@code from} ilegible o que
     * pasa los topes. Un componente que no está en el catálogo queda sin componentes propios.
     *
     * @param from los componentes directos de cada ítem del catálogo; nulo = ilegible
     */
    static Recetas de(Collection<Integer> completos, Map<Integer, List<Integer>> from) {
        Map<Integer, List<Integer>> directos = new HashMap<>();
        for (int completo : completos) {
            Map<Integer, List<Integer>> propias = new HashMap<>();
            if (contar(completo, from, new ArrayList<>(), propias, 0) >= 0) {
                directos.putAll(propias);
            }
        }
        return new Recetas(Map.copyOf(directos));
    }

    /**
     * Cuántos componentes van con los de este ítem, o -1 si la receta es anómala.
     *
     * @param camino del completo al ítem actual, para cortar los ciclos
     */
    private static int contar(int item, Map<Integer, List<Integer>> from, List<Integer> camino,
            Map<Integer, List<Integer>> propias, int cuenta) {
        List<Integer> partes = from.containsKey(item) ? from.get(item) : List.of();
        if (partes == null || camino.contains(item) || (camino.size() == MAXIMA_PROFUNDIDAD && !partes.isEmpty())) {
            return -1;
        }
        propias.put(item, List.copyOf(partes));
        camino.add(item);
        for (int parte : partes) {
            cuenta = cuenta == MAXIMO_COMPONENTES ? -1 : contar(parte, from, camino, propias, cuenta + 1);
            if (cuenta < 0) {
                return -1;
            }
        }
        camino.removeLast();
        return cuenta;
    }

    boolean conoce(int item) {
        return directos.containsKey(item);
    }

    List<Integer> partes(int item) {
        return directos.getOrDefault(item, List.of());
    }
}
