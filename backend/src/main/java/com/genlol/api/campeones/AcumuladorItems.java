package com.genlol.api.campeones;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Los ítems (KAN-108), desde los eventos de compra y venta de cada Partida (los "deshacer" ya vienen aplicados).
 * Una Partida sin eventos no cuenta.
 * <ul>
 * <li>Iniciales: lo comprado hasta el segundo 90, menos lo vendido hasta ese segundo. Con repetidos, ordenado por
 * id y sin las baratijas. Si no queda nada, la Partida no cuenta en iniciales.</li>
 * <li>Completos: cada uno cuenta una vez, en su primera compra, aunque después se venda o se recompre. Un ítem que
 * no está en el catálogo se saltea, así que los siguientes corren una posición.</li>
 * <li>Core: los 3 primeros completos, en orden de compra. Con menos, la Partida no cuenta. Se muestran los 3 más
 * jugados (KAN-117); los mismos ítems en otro orden son otro core.</li>
 * <li>Opciones: en las posiciones 4, 5 y 6, sobre todas las Partidas que llegaron a esa posición, los 3 más
 * jugados sin contar los del core más jugado.</li>
 * <li>Caminos (KAN-118): por cada ítem de los cores mostrados, en qué orden se compran sus componentes, sobre todas
 * las Partidas que lo completaron. No se guarda qué componente usó cada ítem, así que se infiere: los completos se
 * procesan en orden de compra y cada uno toma, de lo comprado antes y no vendido, lo que pide su {@link Receta}.</li>
 * </ul>
 */
final class AcumuladorItems {

    /** Hasta este segundo, inclusive, una compra o venta es de los iniciales. */
    static final int SEGUNDOS_INICIALES = 90;

    /** Centinela, Alteración de Visión Lejana y Lente del Oráculo. Fijas: los iniciales no usan el catálogo. */
    static final Set<Integer> BARATIJAS = Set.of(3340, 3363, 3364);

    private static final int TAMANO_CORE = 3;
    private static final int CORES_MOSTRADOS = 3;
    private static final int PRIMERA_OPCION = 4;
    private static final int ULTIMA_OPCION = 6;
    private static final int OPCIONES_POR_POSICION = 3;

    /** Nulo sin catálogo: solo se calculan los iniciales. */
    private final CatalogoItems catalogo;
    private final Recuento iniciales = new Recuento();
    private final Recuento core = new Recuento();
    private final List<Recuento> opciones = IntStream.rangeClosed(PRIMERA_OPCION, ULTIMA_OPCION)
            .mapToObj(posicion -> new Recuento()).toList();
    /** Por ítem completo; solo guarda conteos por secuencia, y una secuencia no pasa del largo de la receta. */
    private final Map<Integer, Recuento> caminos = new HashMap<>();

    AcumuladorItems(CatalogoItems catalogo) {
        this.catalogo = catalogo;
    }

    void agregar(FilaCampeon fila) {
        if (fila.eventos() == null || fila.eventos().isEmpty()) {
            return;
        }
        // Orden estable: a igual segundo vale el orden guardado.
        List<FilaCampeon.Evento> eventos = new ArrayList<>(fila.eventos());
        eventos.sort(Comparator.comparingInt(FilaCampeon.Evento::segundo));
        sumarIniciales(eventos, fila.gano());
        if (catalogo != null) {
            sumarCompletos(eventos, fila.gano());
        }
    }

    private void sumarIniciales(List<FilaCampeon.Evento> eventos, boolean gano) {
        List<Integer> items = new ArrayList<>();
        for (FilaCampeon.Evento evento : eventos) {
            if (evento.segundo() > SEGUNDOS_INICIALES) {
                break;
            }
            if (BARATIJAS.contains(evento.item())) {
                continue;
            }
            if (evento.venta()) {
                items.remove(Integer.valueOf(evento.item()));
            } else {
                items.add(evento.item());
            }
        }
        if (!items.isEmpty()) {
            items.sort(null);
            iniciales.sumar(items, gano);
        }
    }

    private void sumarCompletos(List<FilaCampeon.Evento> eventos, boolean gano) {
        var comprados = new LinkedHashSet<Integer>();
        List<Integer> sueltos = new ArrayList<>();
        for (FilaCampeon.Evento evento : eventos) {
            Integer item = evento.item();
            if (evento.venta()) {
                // De varias copias se vende la última.
                int vendido = sueltos.lastIndexOf(item);
                if (vendido >= 0) {
                    sueltos.remove(vendido);
                }
            } else if (!catalogo.completo(item)) {
                sueltos.add(item);
            } else if (comprados.add(item)) {
                Receta receta = catalogo.recetas().get(item);
                if (receta != null) {
                    caminos.computeIfAbsent(item, k -> new Recuento()).sumar(receta.tomarDe(sueltos), gano);
                }
            }
        }
        List<Integer> completos = List.copyOf(comprados);
        if (completos.size() >= TAMANO_CORE) {
            core.sumar(completos.subList(0, TAMANO_CORE), gano);
        }
        for (int posicion = PRIMERA_OPCION; posicion <= Math.min(ULTIMA_OPCION, completos.size()); posicion++) {
            opciones.get(posicion - PRIMERA_OPCION).sumar(List.of(completos.get(posicion - 1)), gano);
        }
    }

    Estadisticas.Items resultado() {
        Estadisticas.ConjuntoItems mostrados = conjunto(iniciales);
        if (catalogo == null) {
            return new Estadisticas.Items(mostrados, false, null, null, null);
        }
        List<Recuento.Opcion> cores = core.masJugadas(CORES_MOSTRADOS, Set.of());
        // Solo los del primero: con los de los tres casi no quedarían opciones.
        Set<Integer> delCore = cores.isEmpty() ? Set.of() : Set.copyOf(cores.getFirst().ids());
        List<Estadisticas.OpcionesDePosicion> porPosicion = IntStream.range(0, opciones.size())
                .mapToObj(i -> new Estadisticas.OpcionesDePosicion(PRIMERA_OPCION + i, opciones.get(i).total(),
                        opciones.get(i).masJugadas(OPCIONES_POR_POSICION, delCore).stream()
                                .map(o -> new Estadisticas.OpcionItem(o.ids().getFirst(), o.conteo().partidas(),
                                        o.conteo().victorias(), CalculoEstadisticas.winrate(o.conteo())))
                                .toList()))
                .toList();
        return new Estadisticas.Items(mostrados, true, new Estadisticas.Cores(core.total(), cores.stream()
                .map(o -> new Estadisticas.OpcionCore(o.ids(), o.conteo().partidas(), o.conteo().victorias(),
                        CalculoEstadisticas.winrate(o.conteo())))
                .toList()), porPosicion, caminos(cores));
    }

    private List<Estadisticas.Camino> caminos(List<Recuento.Opcion> cores) {
        return cores.stream().flatMap(core -> core.ids().stream()).distinct().filter(caminos::containsKey)
                .map(item -> {
                    Recuento.Opcion camino = caminos.get(item).masJugada();
                    return new Estadisticas.Camino(item, camino.conteo().partidas(), caminos.get(item).total(),
                            camino.ids());
                })
                .toList();
    }

    private static Estadisticas.ConjuntoItems conjunto(Recuento recuento) {
        Recuento.Opcion opcion = recuento.masJugada();
        Conteo conteo = opcion == null ? Conteo.CERO : opcion.conteo();
        return new Estadisticas.ConjuntoItems(conteo.partidas(), conteo.victorias(),
                CalculoEstadisticas.winrate(conteo), recuento.total(), opcion == null ? null : opcion.ids());
    }
}
