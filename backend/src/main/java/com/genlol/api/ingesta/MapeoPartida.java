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
    /** Topes del ícono y el nivel (coinciden con los CHECK de la tabla perfil). */
    static final int ICONO_MAXIMO = 100_000;
    static final int NIVEL_MAXIMO = 10_000;

    private MapeoPartida() {
    }

    static Optional<PartidaImportada> mapear(String idPedido, Plataforma plataforma, PartidaRiot riot) {
        try {
            return mapearValidando(idPedido, plataforma, riot);
        } catch (DatoInvalido | ArithmeticException e) {
            return Optional.empty();
        }
    }

    private static Optional<PartidaImportada> mapearValidando(String idPedido, Plataforma plataforma, PartidaRiot riot) {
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
            if (p.championId() <= 0 || p.teamId() <= 0) {
                return Optional.empty();
            }
            boolean abandono = !remake && duracion > 0 && p.timePlayed() < duracion * FRACCION_MINIMA_JUGADA;
            jugadores.add(new PartidaImportada.Jugador(
                    p.puuid(),
                    recortar(p.riotIdGameName(), 32),
                    recortar(p.riotIdTagline(), 8),
                    corto(p.teamId()),
                    ROLES.contains(p.teamPosition()) ? p.teamPosition() : null,
                    p.championId(),
                    p.win(),
                    abandono,
                    abandono ? noNegativo(p.timePlayed()) : null,
                    corto(p.kills()),
                    corto(p.deaths()),
                    corto(p.assists()),
                    Math.addExact(noNegativo(p.totalMinionsKilled()), noNegativo(p.neutralMinionsKilled())),
                    noNegativo(p.goldEarned()),
                    noNegativo(p.totalDamageDealtToChampions()),
                    noNegativo(p.visionScore()),
                    noNegativo(p.damageDealtToObjectives()),
                    corto(p.turretKills()),
                    corto(p.dragonKills()),
                    corto(p.baronKills()),
                    EstiloDeJuego.de(p, remake),
                    enRango(p.profileIcon(), 0, ICONO_MAXIMO),
                    enRango(p.summonerLevel(), 1, NIVEL_MAXIMO),
                    Equipamiento.de(p)));
        }
        if (jugadores.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PartidaImportada(idPedido, plataforma.codigo(), info.queueId(),
                Instant.ofEpochMilli(info.gameStartTimestamp()), duracion, recortar(info.gameVersion(), 32),
                remake, List.copyOf(jugadores), ObjetivosEquipo.de(info.teams())));
    }

    /** Ids de Riot (de la más nueva a la más vieja) que todavía no están guardados, en el mismo orden. */
    static List<String> pendientes(List<String> ids, Set<String> guardados) {
        return ids.stream().distinct().filter(id -> !guardados.contains(id)).toList();
    }

    /** Valor para una columna smallint no negativa; si no entra, la Partida no es válida. */
    private static short corto(int valor) {
        if (valor < 0 || valor > Short.MAX_VALUE) {
            throw new DatoInvalido();
        }
        return (short) valor;
    }

    /** Ícono o nivel: fuera de rango no invalida la Partida, solo queda sin dato. */
    private static Integer enRango(Integer valor, int minimo, int maximo) {
        return valor != null && valor >= minimo && valor <= maximo ? valor : null;
    }

    private static int noNegativo(int valor) {
        if (valor < 0) {
            throw new DatoInvalido();
        }
        return valor;
    }

    /** Señal interna de dato fuera de rango; sin stacktrace (no es un error del programa). */
    private static final class DatoInvalido extends RuntimeException {
        DatoInvalido() {
            super(null, null, false, false);
        }
    }

    private static String recortar(String valor, int maximo) {
        if (valor == null) {
            return "";
        }
        String limpio = valor.strip();
        return limpio.length() <= maximo ? limpio : limpio.substring(0, maximo);
    }
}
