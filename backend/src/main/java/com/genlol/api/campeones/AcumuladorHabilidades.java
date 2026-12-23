package com.genlol.api.campeones;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La Prioridad de habilidades más jugada (en qué orden se llevan Q, W y E al máximo) y, entre las Partidas con
 * esa prioridad, la habilidad más elegida en cada nivel. La prioridad se determina si al menos dos de las tres
 * llegaron a 5 puntos; la tercera se deduce. Las demás Partidas no cuentan. Puro.
 */
final class AcumuladorHabilidades {

    private static final int BASICAS = 3;
    private static final int PUNTOS_MAXIMOS = 5;
    private static final int NIVELES = 18;

    private final Recuento prioridades = new Recuento();
    /** Por prioridad (hay 6 posibles), lo elegido en cada nivel. */
    private final Map<List<Integer>, Recuento[]> niveles = new HashMap<>();

    void agregar(FilaCampeon fila) {
        List<Integer> habilidades = fila.habilidades();
        List<Integer> prioridad = habilidades == null ? null : prioridad(habilidades);
        if (prioridad == null) {
            return;
        }
        prioridades.sumar(prioridad, fila.gano());
        Recuento[] porNivel = niveles.computeIfAbsent(prioridad, k -> new Recuento[NIVELES]);
        for (int i = 0; i < Math.min(NIVELES, habilidades.size()); i++) {
            if (porNivel[i] == null) {
                porNivel[i] = new Recuento();
            }
            porNivel[i].sumar(List.of(habilidades.get(i)), fila.gano());
        }
    }

    /** Q, W y E en el orden en que llegaron al quinto punto; nulo si llegaron menos de dos. */
    static List<Integer> prioridad(List<Integer> habilidades) {
        int[] puntos = new int[BASICAS + 1];
        List<Integer> orden = new ArrayList<>(BASICAS);
        for (int habilidad : habilidades) {
            if (habilidad >= 1 && habilidad <= BASICAS && ++puntos[habilidad] == PUNTOS_MAXIMOS) {
                orden.add(habilidad);
            }
        }
        if (orden.size() < BASICAS - 1) {
            return null;
        }
        for (int habilidad = 1; orden.size() < BASICAS; habilidad++) {
            if (!orden.contains(habilidad)) {
                orden.add(habilidad);
            }
        }
        return List.copyOf(orden);
    }

    Estadisticas.Habilidades resultado() {
        Recuento.Opcion mejor = prioridades.masJugada();
        if (mejor == null) {
            return new Estadisticas.Habilidades(0, 0, null, 0, null, null);
        }
        List<Integer> porNivel = new ArrayList<>(NIVELES);
        for (Recuento nivel : niveles.get(mejor.ids())) {
            porNivel.add(nivel == null ? null : nivel.masJugada().ids().get(0));
        }
        return new Estadisticas.Habilidades(mejor.conteo().partidas(), mejor.conteo().victorias(),
                CalculoEstadisticas.winrate(mejor.conteo()), prioridades.total(), mejor.ids(), porNivel);
    }
}
