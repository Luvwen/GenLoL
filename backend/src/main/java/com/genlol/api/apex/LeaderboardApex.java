package com.genlol.api.apex;

import java.time.Instant;
import java.util.List;

/**
 * Una página del leaderboard Apex (KAN-91). {@code total} cuenta todos los jugadores de la cola en las
 * regiones pedidas; {@code actualizadoEn} es la publicación más antigua entre ellas (nulo si ninguna tiene
 * snapshot).
 */
public record LeaderboardApex(int total, Instant actualizadoEn, List<PosicionApex> jugadores) {
}
