package com.genlol.api.limites;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Contadores por clave (nivel + IP) en ventanas fijas, y detección de enumeración (muchos Riot IDs
 * distintos por IP). En memoria: con una sola instancia alcanza; con varias, cada una limita lo
 * suyo (el tope global de Riot sigue protegiendo la cuota).
 */
final class LimitadorPorIp {

    private record Ventana(Instant fin, int cuenta) {
    }

    private record Distintos(Instant fin, Set<String> claves) {
    }

    private final ConcurrentHashMap<String, Ventana> ventanas = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Distintos> distintos = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> bloqueos = new ConcurrentHashMap<>();
    private final AtomicInteger llamadas = new AtomicInteger();
    private final LimitesProperties props;
    private final Clock reloj;

    LimitadorPorIp(LimitesProperties props, Clock reloj) {
        this.props = props;
        this.reloj = reloj;
    }

    /**
     * Cuenta una petición.
     *
     * @return 0 si pasa; si no, los segundos hasta que vuelva a poder (al menos 1)
     */
    long intentar(String clave, int tope) {
        purgarSiHaceFalta();
        Instant ahora = reloj.instant();
        Ventana v = ventanas.compute(clave, (k, actual) -> actual == null || !ahora.isBefore(actual.fin())
                ? new Ventana(ahora.plus(props.ventana()), 1)
                : new Ventana(actual.fin(), actual.cuenta() + 1));
        return v.cuenta() <= tope ? 0 : segundosHasta(ahora, v.fin());
    }

    /** Segundos de bloqueo por enumeración que le quedan a la IP, o 0. */
    long bloqueada(String ip) {
        Instant hasta = bloqueos.get(ip);
        if (hasta == null) {
            return 0;
        }
        Instant ahora = reloj.instant();
        if (!ahora.isBefore(hasta)) {
            bloqueos.remove(ip, hasta);
            return 0;
        }
        return segundosHasta(ahora, hasta);
    }

    /**
     * Registra un Riot ID buscado por la IP. Si en la ventana supera los distintos permitidos, la
     * IP queda bloqueada {@code bloqueo}.
     *
     * @return 0 si pasa; si no, los segundos de bloqueo
     */
    long registrarBusqueda(String ip, String riotIdNormalizado) {
        Instant ahora = reloj.instant();
        Distintos d = distintos.compute(ip, (k, actual) -> {
            Distintos vigente = actual == null || !ahora.isBefore(actual.fin())
                    ? new Distintos(ahora.plus(props.ventanaEnumeracion()), new HashSet<>())
                    : actual;
            vigente.claves().add(riotIdNormalizado);
            return vigente;
        });
        if (d.claves().size() <= props.distintos()) {
            return 0;
        }
        Instant hasta = ahora.plus(props.bloqueo());
        bloqueos.put(ip, hasta);
        distintos.remove(ip);
        return segundosHasta(ahora, hasta);
    }

    private void purgarSiHaceFalta() {
        if (llamadas.incrementAndGet() % 1000 != 0 && ventanas.size() < props.maxClaves()) {
            return;
        }
        Instant ahora = reloj.instant();
        ventanas.values().removeIf(v -> !ahora.isBefore(v.fin()));
        distintos.values().removeIf(d -> !ahora.isBefore(d.fin()));
        bloqueos.values().removeIf(hasta -> !ahora.isBefore(hasta));
    }

    private static long segundosHasta(Instant ahora, Instant fin) {
        return Math.max(1, (Duration.between(ahora, fin).toMillis() + 999) / 1000);
    }
}
