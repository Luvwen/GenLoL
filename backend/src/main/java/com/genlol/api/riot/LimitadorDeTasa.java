package com.genlol.api.riot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Límite de salida con ventanas deslizantes, uno por cluster (Riot cuenta los límites por
 * enrutamiento). Cada petición reserva su turno bajo el lock y duerme fuera de él, así que los
 * turnos se asignan en orden y la espera es interrumpible. Si el turno queda más lejos que la
 * espera máxima, falla rápido.
 */
class LimitadorDeTasa {

    private final List<RiotClienteProperties.Limite> limites;
    private final Duration ventanaMayor;
    private final Duration esperaMaxima;
    private final Clock reloj;
    private final Dormidor dormidor;
    private final Map<String, Ventanas> porClave = new ConcurrentHashMap<>();

    LimitadorDeTasa(List<RiotClienteProperties.Limite> limites, Duration esperaMaxima, Clock reloj, Dormidor dormidor) {
        this.limites = List.copyOf(limites);
        this.ventanaMayor = limites.stream().map(RiotClienteProperties.Limite::ventana)
                .max(Duration::compareTo).orElse(Duration.ZERO);
        this.esperaMaxima = esperaMaxima;
        this.reloj = reloj;
        this.dormidor = dormidor;
    }

    /** Bloquea hasta el turno de esta petición. */
    void adquirir(String clave) {
        Duration espera = ventanas(clave).reservar(reloj.instant());
        if (!espera.isZero()) {
            dormidor.dormir(espera);
        }
    }

    /**
     * Turno inmediato para una petición de baja prioridad (KAN-79): reserva solo si hay cupo ahora
     * mismo y sin esperar. Deja libre una parte de cada ventana ({@link #RESERVA_PRIORITARIA_PORCENTAJE}) para las
     * peticiones que sí esperan (búsquedas), y no se cuela delante de turnos ya reservados a futuro.
     *
     * @return true si reservó el turno; false si no hay cupo (no consume nada)
     */
    boolean intentarAhora(String clave) {
        return ventanas(clave).reservarSiHayCupo();
    }

    /** Fracción de cada límite que las peticiones de baja prioridad no pueden usar. */
    static final int RESERVA_PRIORITARIA_PORCENTAJE = 30;

    /** Ninguna petición del cluster sale antes de {@code hasta} (p. ej. tras un 429 con Retry-After). */
    void bloquear(String clave, Instant hasta) {
        ventanas(clave).bloquear(hasta);
    }

    private Ventanas ventanas(String clave) {
        return porClave.computeIfAbsent(clave, k -> new Ventanas());
    }

    private final class Ventanas {
        /** Turnos reservados, en orden; pueden estar en el futuro. */
        private final List<Instant> turnos = new ArrayList<>();
        private Instant bloqueadoHasta = Instant.MIN;

        synchronized Duration reservar(Instant ahora) {
            Instant turno = ahora;
            if (bloqueadoHasta.isAfter(turno)) {
                turno = bloqueadoHasta;
            }
            if (!turnos.isEmpty() && turnos.getLast().isAfter(turno)) {
                turno = turnos.getLast();
            }
            boolean cambio = true;
            while (cambio) {
                cambio = false;
                for (RiotClienteProperties.Limite limite : limites) {
                    Instant desde = turno.minus(limite.ventana());
                    List<Instant> enVentana = turnos.stream().filter(t -> t.isAfter(desde)).toList();
                    if (enVentana.size() >= limite.solicitudes()) {
                        Instant libre = enVentana.get(enVentana.size() - limite.solicitudes()).plus(limite.ventana());
                        if (libre.isAfter(turno)) {
                            turno = libre;
                            cambio = true;
                        }
                    }
                }
            }
            Duration espera = Duration.between(ahora, turno);
            if (espera.compareTo(esperaMaxima) > 0) {
                throw new RiotException.NoDisponible("límite de peticiones alcanzado, reintentar más tarde", null);
            }
            turnos.add(turno);
            Instant viejo = ahora.minus(ventanaMayor);
            turnos.removeIf(t -> !t.isAfter(viejo));
            return espera;
        }

        synchronized boolean reservarSiHayCupo() {
            Instant ahora = reloj.instant();       // dentro del lock: un instante viejo se vería como turno futuro
            if (bloqueadoHasta.isAfter(ahora) || (!turnos.isEmpty() && turnos.getLast().isAfter(ahora))) {
                return false;
            }
            for (RiotClienteProperties.Limite limite : limites) {
                Instant desde = ahora.minus(limite.ventana());
                long enVentana = turnos.stream().filter(t -> t.isAfter(desde)).count();
                long permitidas = (long) limite.solicitudes() * (100 - RESERVA_PRIORITARIA_PORCENTAJE) / 100;
                if (enVentana >= permitidas) {
                    return false;
                }
            }
            turnos.add(ahora);
            Instant viejo = ahora.minus(ventanaMayor);
            turnos.removeIf(t -> !t.isAfter(viejo));
            return true;
        }

        synchronized void bloquear(Instant hasta) {
            if (hasta.isAfter(bloqueadoHasta)) {
                bloqueadoHasta = hasta;
            }
        }
    }
}
