package com.genlol.api.riot;

import java.time.Duration;

/** Espera bloqueante. Se inyecta para que los tests no duerman de verdad. */
@FunctionalInterface
public interface Dormidor {

    void dormir(Duration duracion);

    Dormidor REAL = duracion -> {
        try {
            Thread.sleep(duracion);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RiotException.NoDisponible("espera interrumpida", e);
        }
    };
}
