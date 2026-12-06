package com.genlol.api.riot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/** Reloj manual que también hace de Dormidor: dormir avanza el tiempo y queda registrado. */
class RelojFalso extends Clock implements Dormidor {

    private Instant ahora = Instant.parse("2026-01-01T00:00:00Z");
    final List<Duration> esperas = new ArrayList<>();

    @Override
    public synchronized void dormir(Duration duracion) {
        esperas.add(duracion);
        ahora = ahora.plus(duracion);
    }

    synchronized void avanzar(Duration duracion) {
        ahora = ahora.plus(duracion);
    }

    @Override
    public synchronized Instant instant() {
        return ahora;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
