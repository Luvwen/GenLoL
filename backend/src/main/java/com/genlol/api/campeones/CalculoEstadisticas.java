package com.genlol.api.campeones;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.genlol.api.modelo.Rol;

/** De los conteos por Rol y los bloques acumulados a las estadísticas. Puro. */
final class CalculoEstadisticas {

    private CalculoEstadisticas() {
    }

    /** Sin {@link Presencia} ni {@link Categoria}: no salen de las Partidas del campeón sino del {@link Universo}. */
    static Estadisticas calcular(Filtros filtros, Map<Rol, Conteo> porRol, AcumuladorBloques bloques) {
        Rol rol = rolAplicado(filtros, porRol);
        Conteo conteo = rol == null ? Conteo.CERO : porRol.getOrDefault(rol, Conteo.CERO);
        List<Estadisticas.Posicion> posiciones = Arrays.stream(Rol.values())
                .map(r -> new Estadisticas.Posicion(r, porRol.getOrDefault(r, Conteo.CERO).partidas()))
                .toList();
        return new Estadisticas(filtros.campeonId(), rol, filtros.tier(),
                filtros.region() == null ? null : filtros.region().codigo(),
                conteo.partidas(), conteo.victorias(), winrate(conteo), conteo.muestra(),
                null, null, posiciones, bloques.runas(), bloques.hechizos(), bloques.habilidades(),
                bloques.items());
    }

    /** El pedido o, sin él, el más jugado; nulo sin Partidas. */
    static Rol rolAplicado(Filtros filtros, Map<Rol, Conteo> porRol) {
        return filtros.rol() != null ? filtros.rol() : masJugado(porRol);
    }

    /** El Rol con más Partidas; en empate, el primero en el orden del enum. Nulo sin Partidas. */
    static Rol masJugado(Map<Rol, Conteo> porRol) {
        Rol elegido = null;
        int maximo = 0;
        for (Rol r : Rol.values()) {
            int partidas = porRol.getOrDefault(r, Conteo.CERO).partidas();
            if (partidas > maximo) {
                elegido = r;
                maximo = partidas;
            }
        }
        return elegido;
    }

    /** Porcentaje con un decimal (HALF_UP); nulo con 0 Partidas. */
    static BigDecimal winrate(Conteo conteo) {
        if (conteo.partidas() == 0) {
            return null;
        }
        return BigDecimal.valueOf(conteo.victorias() * 100L)
                .divide(BigDecimal.valueOf(conteo.partidas()), 1, RoundingMode.HALF_UP);
    }
}
