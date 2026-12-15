package com.genlol.api.riot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Circuit breaker: tras N fallas seguidas de Riot (reintentos agotados) deja de llamar durante un
 * tiempo y falla rápido. Al vencer queda semiabierto y deja pasar una sola llamada de prueba (las
 * demás siguen fallando rápido): si falla, se vuelve a abrir; si Riot responde, se cierra. Si la
 * prueba no informa resultado dentro del mismo plazo, se permite otra. Una clave rechazada
 * (401/403) lo abre de inmediato: es un error de configuración que no se arregla reintentando.
 */
class Circuito {

    private final int fallasParaAbrir;
    private final Duration abierto;
    private final Clock reloj;
    private int fallasSeguidas;
    private Instant abiertoHasta = Instant.MIN;
    private boolean semiabierto;
    private Instant pruebaHasta = Instant.MIN;

    Circuito(int fallasParaAbrir, Duration abierto, Clock reloj) {
        this.fallasParaAbrir = fallasParaAbrir;
        this.abierto = abierto;
        this.reloj = reloj;
    }

    synchronized void verificar() {
        Instant ahora = reloj.instant();
        if (ahora.isBefore(abiertoHasta)) {
            throw abiertoException();
        }
        if (!abiertoHasta.equals(Instant.MIN)) {
            semiabierto = true;
            abiertoHasta = Instant.MIN;
        }
        if (semiabierto) {
            if (ahora.isBefore(pruebaHasta)) {
                throw abiertoException();       // ya hay una llamada de prueba en curso
            }
            pruebaHasta = ahora.plus(abierto);
        }
    }

    /**
     * Solo consulta, sin tomar la llamada de prueba: falso si está abierto o semiabierto. Las consultas de
     * baja prioridad (terceros) nunca son la llamada de prueba ni informan resultado.
     */
    synchronized boolean cerrado() {
        return abiertoHasta.equals(Instant.MIN) && !semiabierto;
    }

    synchronized void exito() {
        fallasSeguidas = 0;
        semiabierto = false;
        pruebaHasta = Instant.MIN;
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
        pruebaHasta = Instant.MIN;
    }

    private static RiotException.NoDisponible abiertoException() {
        return new RiotException.NoDisponible("demasiadas fallas seguidas, reintentar más tarde", null);
    }
}
