package com.genlol.api.riot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Límite de salida con ventanas deslizantes, uno por cluster (Riot cuenta los límites por
 * enrutamiento). {@link #adquirir} bloquea hasta que la petición entra en todas las ventanas.
 */
class LimitadorDeTasa {

    private final List<RiotClienteProperties.Limite> limites;
    private final Clock reloj;
    private final Dormidor dormidor;
    private final Map<String, Ventanas> porClave = new ConcurrentHashMap<>();

    LimitadorDeTasa(List<RiotClienteProperties.Limite> limites, Clock reloj, Dormidor dormidor) {
        this.limites = List.copyOf(limites);
        this.reloj = reloj;
        this.dormidor = dormidor;
    }

    void adquirir(String clave) {
        Ventanas ventanas = porClave.computeIfAbsent(clave, k -> new Ventanas());
        synchronized (ventanas) {
            while (true) {
                Duration espera = ventanas.espera(reloj.instant());
                if (espera.isZero()) {
                    ventanas.registrar(reloj.instant());
                    return;
                }
                dormidor.dormir(espera);
            }
        }
    }

    private final class Ventanas {
        private final Deque<Instant> historial = new ArrayDeque<>();

        Duration espera(Instant ahora) {
            Duration mayor = Duration.ZERO;
            for (RiotClienteProperties.Limite limite : limites) {
                Instant desde = ahora.minus(limite.ventana());
                List<Instant> enVentana = historial.stream().filter(t -> t.isAfter(desde)).toList();
                if (enVentana.size() >= limite.solicitudes()) {
                    Instant liberacion = enVentana.get(enVentana.size() - limite.solicitudes()).plus(limite.ventana());
                    Duration espera = Duration.between(ahora, liberacion);
                    if (espera.compareTo(mayor) > 0) {
                        mayor = espera;
                    }
                }
            }
            return mayor.isNegative() ? Duration.ZERO : mayor;
        }

        void registrar(Instant ahora) {
            historial.addLast(ahora);
            Duration ventanaMayor = limites.stream().map(RiotClienteProperties.Limite::ventana)
                    .max(Duration::compareTo).orElse(Duration.ZERO);
            while (!historial.isEmpty() && !historial.peekFirst().isAfter(ahora.minus(ventanaMayor))) {
                historial.removeFirst();
            }
        }
    }
}
