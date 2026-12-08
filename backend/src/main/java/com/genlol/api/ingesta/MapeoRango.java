package com.genlol.api.ingesta;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.genlol.api.riot.RangoRiot;

/**
 * Traduce la respuesta de League-v4 a los rangos que guarda GenLoL. La respuesta no se confía:
 * colas, tiers y divisiones salen de listas cerradas, los números no pueden ser negativos y una
 * entrada inválida se descarta sola, sin invalidar las demás.
 */
final class MapeoRango {

    /** Colas de League-v4 que GenLoL registra → id de la cola (catálogo {@code cola}). */
    static final Map<String, Integer> COLAS = Map.of("RANKED_SOLO_5x5", 420, "RANKED_FLEX_SR", 440);

    private static final Set<String> CON_DIVISION = Set.of("IRON", "BRONZE", "SILVER", "GOLD", "PLATINUM", "EMERALD",
            "DIAMOND");
    private static final Set<String> SIN_DIVISION = Set.of("MASTER", "GRANDMASTER", "CHALLENGER");
    private static final Set<String> DIVISIONES = Set.of("I", "II", "III", "IV");
    /** Tope generoso para LP y partidas: más que esto es un dato roto. */
    static final int MAXIMO = 100_000;

    private MapeoRango() {
    }

    static List<RangoImportado> mapear(List<RangoRiot> entradas) {
        if (entradas == null) {
            return List.of();
        }
        List<RangoImportado> rangos = new ArrayList<>();
        Set<Integer> colasVistas = new HashSet<>();
        for (RangoRiot e : entradas) {
            if (e == null) {
                continue;
            }
            if (e.queueType() == null || e.tier() == null) {
                continue;                       // Set.of/Map.of no aceptan null en contains/get
            }
            Integer cola = COLAS.get(e.queueType());
            if (cola == null || !colasVistas.add(cola)) {
                continue;                       // otra cola (TFT, Arena...) o repetida: se ignora
            }
            String division;
            if (CON_DIVISION.contains(e.tier()) && e.rank() != null && DIVISIONES.contains(e.rank())) {
                division = e.rank();
            } else if (SIN_DIVISION.contains(e.tier())) {
                division = null;                // de Maestro para arriba Riot manda "I": no aplica
            } else {
                continue;
            }
            if (!valido(e.leaguePoints()) || !valido(e.wins()) || !valido(e.losses())) {
                continue;
            }
            rangos.add(new RangoImportado(cola, e.tier(), division, e.leaguePoints(), e.wins(), e.losses()));
        }
        return List.copyOf(rangos);
    }

    private static boolean valido(Integer valor) {
        return valor != null && valor >= 0 && valor <= MAXIMO;
    }
}
