package com.genlol.api.riot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Circuit breaker simple: tras N fallas seguidas de Riot (reintentos agotados) deja de llamar
 * durante un tiempo y falla rápido. Una respuesta correcta lo cierra.
 */
class Circuito {

    private final int fallasParaAbrir;
    private final Duration abierto;
    private final Clock reloj;
    private int fallasSeguidas;
    private Instant abiertoHasta = Instant.MIN;

    Circuito(int fallasParaAbrir, Duration abierto, Clock reloj) {
        this.fallasParaAbrir = fallasParaAbrir;
        this.abierto = abierto;
        this.reloj = reloj;
    }

    synchronized void verificar() {
        if (reloj.instant().isBefore(abiertoHasta)) {
            throw new RiotException.NoDisponible("demasiadas fallas seguidas, reintentar más tarde", null);
        }
    }

    synchronized void exito() {
        fallasSeguidas = 0;
    }

    synchronized void falla() {
        fallasSeguidas++;
        if (fallasSeguidas >= fallasParaAbrir) {
            abiertoHasta = reloj.instant().plus(abierto);
            fallasSeguidas = 0;
        }
    }
}
