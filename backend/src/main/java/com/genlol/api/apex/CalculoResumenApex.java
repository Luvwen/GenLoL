package com.genlol.api.apex;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.genlol.api.modelo.Rol;

/**
 * Cálculo puro del Resumen Apex (ADR 0006), sin base ni Riot: de las partidas ranked válidas de un jugador
 * saca sus roles y campeones más jugados.
 * <ul>
 *   <li>Solo cuentan las partidas de Solo/Duo (420) y Flex (440), juntas.</li>
 *   <li>Con menos de {@code minimo} partidas válidas no hay roles ni campeones.</li>
 *   <li>Roles: los {@code teamPosition} con al menos el 30% de las válidas, hasta 2, del más al menos
 *       jugado. Una posición vacía o desconocida no suma rol, pero la partida cuenta para los campeones.</li>
 *   <li>Campeones: los 3 más jugados; a igual cantidad gana el jugado más recientemente.</li>
 * </ul>
 */
public final class CalculoResumenApex {

    public static final int SOLO_DUO = 420;
    public static final int FLEX = 440;
    static final int MAXIMO_ROLES = 2;
    static final int MAXIMO_CAMPEONES = 3;

    private static final Set<String> ROLES = Set.of(Rol.TOP.name(), Rol.JUNGLE.name(), Rol.MIDDLE.name(),
            Rol.BOTTOM.name(), Rol.UTILITY.name());

    private CalculoResumenApex() {
    }

    /** La fila del jugador en una partida: lo único que se lee del detalle. {@code inicio} en milisegundos. */
    public record PartidaJugada(int queueId, String teamPosition, int championId, long inicio) {
    }

    /** Verdadero si la cola cuenta para el resumen. */
    public static boolean colaValida(int queueId) {
        return queueId == SOLO_DUO || queueId == FLEX;
    }

    private record Acumulado(int cantidad, long ultimo) {
    }

    public static ResumenApex calcular(List<PartidaJugada> partidas, int minimo) {
        List<PartidaJugada> validas = new ArrayList<>();
        for (PartidaJugada p : partidas) {
            if (colaValida(p.queueId()) && p.championId() > 0) {
                validas.add(p);
            }
        }
        int n = validas.size();
        if (n < Math.max(1, minimo)) {
            return new ResumenApex(List.of(), List.of(), n);
        }
        Map<String, Acumulado> porRol = new HashMap<>();
        Map<Integer, Acumulado> porCampeon = new HashMap<>();
        for (PartidaJugada p : validas) {
            if (p.teamPosition() != null && ROLES.contains(p.teamPosition())) {
                porRol.merge(p.teamPosition(), new Acumulado(1, p.inicio()), CalculoResumenApex::sumar);
            }
            porCampeon.merge(p.championId(), new Acumulado(1, p.inicio()), CalculoResumenApex::sumar);
        }
        List<String> roles = porRol.entrySet().stream()
                .filter(e -> e.getValue().cantidad() * 10 >= 3 * n)      // al menos el 30% de las válidas
                .sorted(Map.Entry.<String, Acumulado>comparingByValue(orden()).thenComparing(Map.Entry.comparingByKey()))
                .limit(MAXIMO_ROLES).map(Map.Entry::getKey).toList();
        List<Integer> campeones = porCampeon.entrySet().stream()
                .sorted(Map.Entry.<Integer, Acumulado>comparingByValue(orden()).thenComparing(Map.Entry.comparingByKey()))
                .limit(MAXIMO_CAMPEONES).map(Map.Entry::getKey).toList();
        return new ResumenApex(roles, campeones, n);
    }

    private static Acumulado sumar(Acumulado a, Acumulado b) {
        return new Acumulado(a.cantidad() + b.cantidad(), Math.max(a.ultimo(), b.ultimo()));
    }

    /** Más jugado primero y, a igual cantidad, el jugado más recientemente. */
    private static Comparator<Acumulado> orden() {
        return Comparator.comparingInt(Acumulado::cantidad).reversed()
                .thenComparing(Comparator.comparingLong(Acumulado::ultimo).reversed());
    }
}
