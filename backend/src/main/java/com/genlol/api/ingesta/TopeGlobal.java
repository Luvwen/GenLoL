package com.genlol.api.ingesta;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Tope global de Actualizaciones por minuto (ventana deslizante). El cooldown es por Perfil y no
 * frena a quien recorre muchos Perfiles; esto acota el total y protege la cuota de Riot.
 */
class TopeGlobal {

    private static final Duration VENTANA = Duration.ofMinutes(1);

    private final int maximo;
    private final Clock reloj;
    private final Deque<Instant> usos = new ArrayDeque<>();

    TopeGlobal(int maximo, Clock reloj) {
        this.maximo = maximo;
        this.reloj = reloj;
    }

    /** @return 0 si hay lugar (y lo toma), o los segundos a esperar */
    synchronized long tomar() {
        Instant ahora = reloj.instant();
        while (!usos.isEmpty() && !usos.peekFirst().isAfter(ahora.minus(VENTANA))) {
            usos.removeFirst();
        }
        if (usos.size() < maximo) {
            usos.addLast(ahora);
            return 0;
        }
        long milis = Duration.between(ahora, usos.peekFirst().plus(VENTANA)).toMillis();
        return Math.max(1, (milis + 999) / 1000);
    }
}
