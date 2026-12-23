package com.genlol.api.campeones;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Los componentes que un jugador tiene sueltos en una Partida (KAN-118). Riot no informa cuáles usa cada compra, así
 * que se sigue la regla del juego: comprar un ítem consume los componentes de su receta que ya se tengan, y si falta
 * uno, los componentes de ese. Cada pieza recuerda las compras con las que se armó.
 */
final class Inventario {

    private record Compra(int orden, int item) {
    }

    private record Pieza(int item, List<Compra> compras) {
    }

    private final Recetas recetas;
    private final List<Pieza> piezas = new ArrayList<>();
    private int orden;

    Inventario(Recetas recetas) {
        this.recetas = recetas;
    }

    void comprarComponente(int item) {
        List<Compra> compras = consumir(item);
        compras.add(new Compra(orden++, item));
        piezas.add(new Pieza(item, compras));
    }

    /** Las compras de componentes con las que se armó, en orden; vacía si se compró de una vez. */
    List<Integer> comprarCompleto(int item) {
        List<Compra> compras = consumir(item);
        compras.sort(Comparator.comparingInt(Compra::orden));
        return compras.stream().map(Compra::item).toList();
    }

    /** Se va con todo lo que se usó para armarlo. De varias copias, la última; sin ninguna suelta, no cambia nada. */
    void vender(int item) {
        for (int i = piezas.size() - 1; i >= 0; i--) {
            if (piezas.get(i).item() == item) {
                piezas.remove(i);
                return;
            }
        }
    }

    private List<Compra> consumir(int item) {
        List<Compra> usadas = new ArrayList<>();
        consumir(item, usadas);
        return usadas;
    }

    private void consumir(int item, List<Compra> usadas) {
        for (int parte : recetas.partes(item)) {
            Pieza pieza = sacar(parte);
            if (pieza != null) {
                usadas.addAll(pieza.compras());
            } else {
                consumir(parte, usadas);
            }
        }
    }

    /** La copia más vieja; nula si no hay. */
    private Pieza sacar(int item) {
        for (int i = 0; i < piezas.size(); i++) {
            if (piezas.get(i).item() == item) {
                return piezas.remove(i);
            }
        }
        return null;
    }
}
