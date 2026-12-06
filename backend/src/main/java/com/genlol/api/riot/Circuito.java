package com.genlol.api.riot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Circuit breaker: tras N fallas seguidas de Riot (reintentos agotados) deja de llamar durante un
 * tiempo y falla rápido. Al vencer queda semiabierto: si la siguiente llamada falla, se vuelve a
 * abrir enseguida; si responde, se cierra. Una clave rechazada (401/403) lo abre de inmediato,
 * porque es un error de configuración que no se arregla reintentando.
 */
class Circuito {

    private final int fallasParaAbrir;
    private final Duration abierto;
    private final Clock reloj;
    private int fallasSeguidas;
    private boolean semiabierto;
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
        if (!abiertoHasta.equals(Instant.MIN)) {
            semiabierto = true;
            abiertoHasta = Instant.MIN;
        }
    }

    synchronized void exito() {
        fallasSeguidas = 0;
        semiabierto = false;
    }

    synchronized void falla() {
        fallasSeguidas++;
        if (semiabierto || fallasSeguidas >= fallasParaAbrir) {
            abrir();
        }
    }

    synchronized void abrir() {
        abiertoHasta = reloj.instant().plus(abierto);
        fallasSeguidas = 0;
        semiabierto = false;
    }
}
