package com.genlol.api.lectura;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Duo probable (KAN-46): dos jugadores del mismo equipo en una Partida que jugaron juntos, en el
 * mismo equipo, 2 o más Partidas guardadas. Se calcula al leer; no se guarda.
 */
final class Duos {

    static final int MINIMO_PARTIDAS_JUNTOS = 2;

    /** Un jugador en una Partida (ids internos: nunca salen en la respuesta). */
    record Jugador(long partida, long perfil, int equipo) {
    }

    /** Par de Perfiles sin orden: siempre el id menor primero. */
    record Par(long menor, long mayor) {
        static Par de(long a, long b) {
            return new Par(Math.min(a, b), Math.max(a, b));
        }
    }

    private Duos() {
    }

    /** Los jugadores que tienen al menos un duo probable en su equipo de esa Partida. */
    static Set<Jugador> marcar(List<Jugador> jugadores, Map<Par, Integer> partidasJuntos) {
        Set<Jugador> duos = new HashSet<>();
        for (Jugador a : jugadores) {
            for (Jugador b : jugadores) {
                if (a.partida() == b.partida() && a.equipo() == b.equipo() && a.perfil() != b.perfil()
                        && partidasJuntos.getOrDefault(Par.de(a.perfil(), b.perfil()), 0) >= MINIMO_PARTIDAS_JUNTOS) {
                    duos.add(a);
                    break;
                }
            }
        }
        return duos;
    }
}
