package com.genlol.api.campeones;

import java.util.List;

/** El par de hechizos más jugado, sin importar en qué tecla va cada uno. Puro. */
final class AcumuladorHechizos {

    private final Recuento pares = new Recuento();

    void agregar(FilaCampeon fila) {
        Integer uno = fila.hechizo1();
        Integer otro = fila.hechizo2();
        if (uno == null || otro == null) {
            return;
        }
        pares.sumar(List.of(Math.min(uno, otro), Math.max(uno, otro)), fila.gano());
    }

    Estadisticas.Hechizos resultado() {
        Recuento.Opcion mejor = pares.masJugada();
        if (mejor == null) {
            return new Estadisticas.Hechizos(0, 0, null, 0, null, null);
        }
        return new Estadisticas.Hechizos(mejor.conteo().partidas(), mejor.conteo().victorias(),
                CalculoEstadisticas.winrate(mejor.conteo()), pares.total(), mejor.ids().get(0), mejor.ids().get(1));
    }
}
