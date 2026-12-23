package com.genlol.api.campeones;

import java.util.HashMap;
import java.util.Map;

import com.genlol.api.modelo.Rol;

/**
 * Todas las Partidas de una combinación de tier y región, sin importar el campeón (KAN-114). De acá salen el
 * numerador y el denominador del pick rate y del ban rate, y la comparación entre campeones ({@link Categoria}).
 *
 * @param porTier         si está filtrado por tier: entonces la base son participaciones y no hay baneos
 * @param base            Partidas o, con tier, participaciones de ese tier (también las que no tienen Rol)
 * @param elegidos        Partidas y victorias de cada campeón en cada Rol; los que no se jugaron no están
 * @param conDatoDeBaneos Partidas de las que se saben los baneos
 * @param baneados        en cuántas de ellas se baneó cada campeón
 */
record Universo(boolean porTier, int base, Map<Integer, Map<Rol, Conteo>> elegidos, int conDatoDeBaneos,
        Map<Integer, Integer> baneados) {

    static Universo sinTier(int partidas, Map<Integer, Map<Rol, Conteo>> elegidos, int conDatoDeBaneos,
            Map<Integer, Integer> baneados) {
        return new Universo(false, partidas, elegidos, conDatoDeBaneos, baneados);
    }

    static Universo conTier(int participaciones, Map<Integer, Map<Rol, Conteo>> elegidos) {
        return new Universo(true, participaciones, elegidos, 0, Map.of());
    }

    /** {@code rol} nulo = 0. */
    int elegido(int campeonId, Rol rol) {
        return rol == null ? 0
                : elegidos.getOrDefault(campeonId, Map.of()).getOrDefault(rol, Conteo.CERO).partidas();
    }

    int baneado(int campeonId) {
        return baneados.getOrDefault(campeonId, 0);
    }

    /** Los campeones con al menos {@code minimo} Partidas en ese Rol. */
    Map<Integer, Conteo> conPartidas(Rol rol, int minimo) {
        Map<Integer, Conteo> campeones = new HashMap<>();
        elegidos.forEach((campeon, porRol) -> {
            Conteo conteo = porRol.getOrDefault(rol, Conteo.CERO);
            if (conteo.partidas() >= minimo) {
                campeones.put(campeon, conteo);
            }
        });
        return campeones;
    }
}
