package com.genlol.api.apex;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.genlol.api.riot.EntradaApexRiot;
import com.genlol.api.riot.LigaApexRiot;
import com.genlol.api.riot.TierApex;

/**
 * De las ligas de Riot a las filas del snapshot. Lo que manda Riot no se confía: las entradas
 * inválidas se descartan y, si un PUUID aparece en dos tiers (cambio en vivo), gana el más alto.
 */
final class MapeoApex {

    private static final Pattern PUUID = Pattern.compile("^[A-Za-z0-9_-]{1,78}$");
    private static final Pattern DIVISION = Pattern.compile("^(I|II|III|IV)$");

    private MapeoApex() {
    }

    /** Acumula la liga de un tier en {@code destino}, por PUUID. */
    static void acumular(Map<String, FilaApex> destino, TierApex tier, LigaApexRiot liga) {
        if (liga == null || liga.entries() == null) {
            return;
        }
        for (EntradaApexRiot e : liga.entries()) {
            FilaApex fila = mapear(tier, e);
            if (fila == null) {
                continue;
            }
            destino.merge(fila.puuid(), fila, MapeoApex::elMejor);
        }
    }

    /** Une las ligas de los tiers; vacío = nada que guardar. */
    static Collection<FilaApex> unir(Map<TierApex, LigaApexRiot> ligas) {
        Map<String, FilaApex> porPuuid = new HashMap<>();
        ligas.forEach((tier, liga) -> acumular(porPuuid, tier, liga));
        return List.copyOf(porPuuid.values());
    }

    static FilaApex mapear(TierApex tier, EntradaApexRiot e) {
        if (e == null || e.puuid() == null || !PUUID.matcher(e.puuid()).matches()) {
            return null;
        }
        if (e.leaguePoints() == null || e.leaguePoints() < 0 || e.wins() == null || e.wins() < 0
                || e.losses() == null || e.losses() < 0) {
            return null;
        }
        String division = e.rank() != null && DIVISION.matcher(e.rank()).matches() ? e.rank() : null;
        return new FilaApex(e.puuid(), new EntradaApex(tier.name(), e.leaguePoints(), division, e.wins(), e.losses(),
                Boolean.TRUE.equals(e.veteran()), Boolean.TRUE.equals(e.inactive()),
                Boolean.TRUE.equals(e.freshBlood()), Boolean.TRUE.equals(e.hotStreak())));
    }

    private static FilaApex elMejor(FilaApex a, FilaApex b) {
        TierApex ta = TierApex.valueOf(a.entrada().tier());
        TierApex tb = TierApex.valueOf(b.entrada().tier());
        if (ta != tb) {
            return ta.superiorA(tb) ? a : b;
        }
        return a.entrada().ligaPuntos() >= b.entrada().ligaPuntos() ? a : b;
    }
}
