package com.genlol.api.apex;

/** Un jugador del leaderboard con su posición (desde 1) en el orden de la cola pedida. */
public record PosicionApex(int rank, FilaLeaderboard fila) {
}
