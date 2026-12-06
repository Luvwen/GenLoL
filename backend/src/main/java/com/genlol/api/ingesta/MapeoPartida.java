package com.genlol.api.ingesta;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;

/**
 * Traduce una Partida de Riot al modelo propio y la valida antes de guardarla. Las respuestas de
 * Riot no son confiables: si algo no cierra, la Partida se descarta (vacío) en lugar de guardarse
 * a medias.
 */
final class MapeoPartida {

    private static final Set<String> ROLES = Set.of("TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY");
    private static final Pattern PUUID = Pattern.compile("^[A-Za-z0-9_-]{1,78}$");
    /** Jugado menos que esto (fracción de la duración) = Abandono: más del 25 % fuera de la Partida. */
    static final double FRACCION_MINIMA_JUGADA = 0.75;

    private MapeoPartida() {
    }

    static Optional<PartidaImportada> mapear(String idPedido, Plataforma plataforma, PartidaRiot riot) {
        if (riot == null || riot.metadata() == null || riot.info() == null || riot.info().participants() == null
                || !idPedido.equals(riot.metadata().matchId())) {
            return Optional.empty();
        }
        PartidaRiot.Info info = riot.info();
        if (info.queueId() <= 0 || info.gameStartTimestamp() <= 0 || info.gameDuration() < 0
                || info.gameDuration() > Integer.MAX_VALUE) {
            return Optional.empty();
        }
        int duracion = (int) info.gameDuration();
        boolean remake = info.participants().stream().anyMatch(PartidaRiot.Participante::gameEndedInEarlySurrender);

        List<PartidaImportada.Jugador> jugadores = new ArrayList<>();
        Set<String> vistos = new LinkedHashSet<>();
        for (PartidaRiot.Participante p : info.participants()) {
            if (p == null || "BOT".equals(p.puuid())) {
                continue;                       // bots (Coop vs IA): no son Perfiles
            }
            if (p.puuid() == null || !PUUID.matcher(p.puuid()).matches() || !vistos.add(p.puuid())) {
                return Optional.empty();
            }
            boolean abandono = !remake && duracion > 0 && p.timePlayed() < duracion * FRACCION_MINIMA_JUGADA;
            jugadores.add(new PartidaImportada.Jugador(
                    p.puuid(),
                    recortar(p.riotIdGameName(), 32),
                    recortar(p.riotIdTagline(), 8),
                    (short) p.teamId(),
                    ROLES.contains(p.teamPosition()) ? p.teamPosition() : null,
                    p.championId(),
                    p.win(),
                    abandono,
                    abandono ? Math.max(p.timePlayed(), 0) : null,
                    (short) p.kills(),
                    (short) p.deaths(),
                    (short) p.assists(),
                    p.totalMinionsKilled() + p.neutralMinionsKilled(),
                    p.goldEarned(),
                    p.totalDamageDealtToChampions(),
                    p.visionScore(),
                    p.damageDealtToObjectives(),
                    (short) p.turretKills(),
                    (short) p.dragonKills(),
                    (short) p.baronKills()));
        }
        if (jugadores.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PartidaImportada(idPedido, plataforma.codigo(), info.queueId(),
                Instant.ofEpochMilli(info.gameStartTimestamp()), duracion, recortar(info.gameVersion(), 32),
                remake, List.copyOf(jugadores)));
    }

    /** Ids de Riot (de la más nueva a la más vieja) que todavía no están guardados, en el mismo orden. */
    static List<String> pendientes(List<String> ids, Set<String> guardados) {
        return ids.stream().distinct().filter(id -> !guardados.contains(id)).toList();
    }

    private static String recortar(String valor, int maximo) {
        if (valor == null) {
            return "";
        }
        String limpio = valor.strip();
        return limpio.length() <= maximo ? limpio : limpio.substring(0, maximo);
    }
}
