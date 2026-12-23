package com.genlol.api.campeones;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Partidas y victorias por opción (una lista de ids) y la más jugada. En empate: más victorias y después los ids
 * menores, comparados en orden lexicográfico. Puro.
 */
final class Recuento {

    record Opcion(List<Integer> ids, Conteo conteo) {
    }

    private final Map<List<Integer>, int[]> opciones = new HashMap<>();
    private int total;

    void sumar(List<Integer> ids, boolean gano) {
        int[] cuenta = opciones.computeIfAbsent(ids, k -> new int[2]);
        cuenta[0]++;
        cuenta[1] += gano ? 1 : 0;
        total++;
    }

    /** Cuántas veces se sumó, en todas las opciones. */
    int total() {
        return total;
    }

    /** Nula si no se sumó nada. */
    Opcion masJugada() {
        List<Integer> ids = null;
        int[] mejor = null;
        for (var opcion : opciones.entrySet()) {
            if (mejor == null || gana(opcion.getKey(), opcion.getValue(), ids, mejor)) {
                ids = opcion.getKey();
                mejor = opcion.getValue();
            }
        }
        return ids == null ? null : new Opcion(ids, new Conteo(mejor[0], mejor[1]));
    }

    private static boolean gana(List<Integer> ids, int[] cuenta, List<Integer> otros, int[] otra) {
        if (cuenta[0] != otra[0]) {
            return cuenta[0] > otra[0];
        }
        if (cuenta[1] != otra[1]) {
            return cuenta[1] > otra[1];
        }
        for (int i = 0; i < Math.min(ids.size(), otros.size()); i++) {
            int orden = Integer.compare(ids.get(i), otros.get(i));
            if (orden != 0) {
                return orden < 0;
            }
        }
        return ids.size() < otros.size();
    }
}
