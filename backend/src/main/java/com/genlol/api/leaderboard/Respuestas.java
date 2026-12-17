package com.genlol.api.leaderboard;

import java.time.Instant;
import java.util.List;

import com.genlol.api.apex.ApexSnapshotService;
import com.genlol.api.apex.EntradaApex;
import com.genlol.api.apex.LeaderboardApex;
import com.genlol.api.apex.PosicionApex;
import com.genlol.api.riot.ColaApex;

/** Contrato JSON del leaderboard (KAN-91). Sin PUUID: los jugadores se identifican por su Riot ID. */
final class Respuestas {

    private Respuestas() {
    }

    /**
     * Una página. {@code region} es nula si se pidieron todas; {@code actualizadoEn} es la publicación más
     * antigua de la cola pedida entre las regiones incluidas (nulo si ninguna tiene snapshot).
     */
    record Leaderboard(String cola, String region, int pagina, int tamano, int total, int totalPaginas,
            Instant actualizadoEn, List<Jugador> jugadores) {
    }

    /**
     * {@code tier} y {@code ligaPuntos} son los de la cola pedida; {@code solo} y {@code flex}, el detalle
     * de cada cola (nulo donde no está en Apex). {@code roles} (TOP, JUNGLE, MIDDLE, BOTTOM, UTILITY) y
     * {@code campeones} (ids de campeón como texto) son los del Resumen Apex (KAN-101); vacíos si todavía no
     * se calculó o no hubo partidas suficientes.
     */
    record Jugador(int rank, String nombreJuego, String etiqueta, Integer iconoId, String region, String tier,
            int ligaPuntos, Cola solo, Cola flex, List<String> roles, List<String> campeones) {
    }

    /** El rango en una cola; {@code winrate} es el porcentaje entero de victorias. */
    record Cola(String tier, int ligaPuntos, int victorias, int derrotas, int winrate) {
    }

    static Leaderboard de(ColaApex cola, String region, int pagina, LeaderboardApex datos) {
        int tamano = ApexSnapshotService.TAMANO_LEADERBOARD;
        int totalPaginas = (datos.total() + tamano - 1) / tamano;
        List<Jugador> jugadores = datos.jugadores().stream().map(p -> jugador(cola, p)).toList();
        return new Leaderboard(codigo(cola), region, pagina, tamano, datos.total(), totalPaginas,
                datos.actualizadoEn(), jugadores);
    }

    static String codigo(ColaApex cola) {
        return cola == ColaApex.SOLO ? "solo" : "flex";
    }

    private static Jugador jugador(ColaApex cola, PosicionApex posicion) {
        var fila = posicion.fila();
        Cola otra = cola(fila.otra());
        Cola pedida = cola(fila.pedida());
        return new Jugador(posicion.rank(), fila.nombreJuego(), fila.etiqueta(), fila.iconoId(), fila.region(),
                pedida.tier(), pedida.ligaPuntos(), cola == ColaApex.SOLO ? pedida : otra,
                cola == ColaApex.FLEX ? pedida : otra, fila.roles(),
                fila.campeones().stream().map(String::valueOf).toList());
    }

    static Cola cola(EntradaApex entrada) {
        if (entrada == null) {
            return null;
        }
        int partidas = entrada.victorias() + entrada.derrotas();
        int winrate = partidas == 0 ? 0 : (entrada.victorias() * 100 + partidas / 2) / partidas;
        return new Cola(entrada.tier(), entrada.ligaPuntos(), entrada.victorias(), entrada.derrotas(), winrate);
    }
}
