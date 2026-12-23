package com.genlol.api.campeones;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Los componentes de un ítem completo, directos e indirectos (KAN-118), como un árbol en preorden: los descendientes
 * de un componente son los que le siguen hasta {@code fin}. Un componente que se pide dos veces está dos veces. Pura.
 */
record Receta(List<Componente> componentes) {

    /** Con más niveles o más componentes, la receta no se usa: el catálogo es externo. */
    static final int MAXIMA_PROFUNDIDAD = 8;
    static final int MAXIMO_COMPONENTES = 64;

    /** @param fin índice que sigue al último descendiente */
    record Componente(int id, int nivel, int fin) {
    }

    /**
     * Nula si la receta es anómala: tiene un ciclo, un componente con {@code from} ilegible o pasa los topes. Un
     * componente que no está en el catálogo queda sin componentes propios.
     *
     * @param from los componentes directos de cada ítem del catálogo; nulo = ilegible
     */
    static Receta de(int item, Map<Integer, List<Integer>> from) {
        List<Componente> componentes = new ArrayList<>();
        return agregar(item, from, new ArrayList<>(), componentes) ? new Receta(List.copyOf(componentes)) : null;
    }

    /** @param camino del ítem completo al actual, para cortar los ciclos */
    private static boolean agregar(int item, Map<Integer, List<Integer>> from, List<Integer> camino,
            List<Componente> componentes) {
        List<Integer> directos = from.containsKey(item) ? from.get(item) : List.of();
        if (directos == null || camino.contains(item) || (camino.size() == MAXIMA_PROFUNDIDAD && !directos.isEmpty())) {
            return false;
        }
        camino.add(item);
        for (int directo : directos) {
            int lugar = componentes.size();
            if (lugar == MAXIMO_COMPONENTES) {
                return false;
            }
            componentes.add(null);
            if (!agregar(directo, from, camino, componentes)) {
                return false;
            }
            componentes.set(lugar, new Componente(directo, camino.size(), componentes.size()));
        }
        camino.removeLast();
        return true;
    }

    /**
     * Saca de {@code compras} las que se usaron en este ítem y las devuelve en orden de compra. Cada compra ocupa un
     * lugar de la receta; comprar un componente intermedio cubre también los suyos que falten, así que una copia
     * posterior de esos no es de este ítem.
     */
    List<Integer> tomarDe(List<Integer> compras) {
        List<Integer> tomadas = new ArrayList<>();
        boolean[] cubiertos = new boolean[componentes.size()];
        for (Iterator<Integer> i = compras.iterator(); i.hasNext();) {
            int compra = i.next();
            int lugar = lugarLibre(compra, cubiertos);
            if (lugar >= 0) {
                Arrays.fill(cubiertos, lugar, componentes.get(lugar).fin(), true);
                tomadas.add(compra);
                i.remove();
            }
        }
        return List.copyOf(tomadas);
    }

    /** El más profundo: si después se compra el intermedio, el lugar directo sigue libre. -1 = ninguno. */
    private int lugarLibre(int id, boolean[] cubiertos) {
        int elegido = -1;
        for (int i = 0; i < cubiertos.length; i++) {
            if (!cubiertos[i] && componentes.get(i).id() == id
                    && (elegido < 0 || componentes.get(i).nivel() > componentes.get(elegido).nivel())) {
                elegido = i;
            }
        }
        return elegido;
    }
}
