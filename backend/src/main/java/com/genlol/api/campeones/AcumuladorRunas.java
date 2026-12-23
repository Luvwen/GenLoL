package com.genlol.api.campeones;

import java.util.ArrayList;
import java.util.List;

/**
 * La página de runas más jugada, como una unidad. Solo cuentan las páginas completas: los dos estilos, 4 runas
 * principales, 2 secundarias y 3 fragmentos. El orden de las secundarias no distingue páginas. Puro.
 */
final class AcumuladorRunas {

    private static final int PRINCIPALES = 4;
    private static final int SECUNDARIAS = 2;
    private static final int FRAGMENTOS = 3;

    private final Recuento paginas = new Recuento();

    void agregar(FilaCampeon fila) {
        if (fila.estiloPrincipal() == null || fila.estiloSecundario() == null
                || !mide(fila.principales(), PRINCIPALES) || !mide(fila.secundarias(), SECUNDARIAS)
                || !mide(fila.fragmentos(), FRAGMENTOS)) {
            return;
        }
        // Largos fijos: la lista plana se desempata en el orden de los campos.
        List<Integer> pagina = new ArrayList<>(11);
        pagina.add(fila.estiloPrincipal());
        pagina.addAll(fila.principales());
        pagina.add(fila.estiloSecundario());
        pagina.addAll(fila.secundarias().stream().sorted().toList());
        pagina.addAll(fila.fragmentos());
        paginas.sumar(pagina, fila.gano());
    }

    private static boolean mide(List<Integer> lista, int largo) {
        return lista != null && lista.size() == largo;
    }

    Estadisticas.Runas resultado() {
        Recuento.Opcion mejor = paginas.masJugada();
        if (mejor == null) {
            return new Estadisticas.Runas(0, 0, null, 0, null, null, null, null, null);
        }
        List<Integer> ids = mejor.ids();
        return new Estadisticas.Runas(mejor.conteo().partidas(), mejor.conteo().victorias(),
                CalculoEstadisticas.winrate(mejor.conteo()), paginas.total(), ids.get(0),
                List.copyOf(ids.subList(1, 5)), ids.get(5), List.copyOf(ids.subList(6, 8)),
                List.copyOf(ids.subList(8, 11)));
    }
}
