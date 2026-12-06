package com.genlol.api.limites;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
    private final AtomicReference<Instant> ultimaPurga;
    private final LimitesProperties props;
    private final Clock reloj;

    LimitadorPorIp(LimitesProperties props, Clock reloj) {
        this.props = props;
        this.reloj = reloj;
        this.ultimaPurga = new AtomicReference<>(reloj.instant());
    }

    /**
     * Cuenta una petición. Con {@code maxClaves} claves vigentes (tope duro de memoria) una clave
     * nueva se rechaza: a esa escala es un ataque distribuido y es preferible cerrar a quedarse sin memoria.
     *
     * @return 0 si pasa; si no, los segundos hasta que vuelva a poder (al menos 1)
     */
    long intentar(String clave, int tope) {
        purgarSiHaceFalta();
        Instant ahora = reloj.instant();
        if (ventanas.size() >= props.maxClaves() && !ventanas.containsKey(clave)) {
            return segundosHasta(ahora, ahora.plus(props.ventana()));
        }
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
        int[] cantidad = new int[1];
        distintos.compute(ip, (k, actual) -> {
            Distintos vigente = actual == null || !ahora.isBefore(actual.fin())
                    ? new Distintos(ahora.plus(props.ventanaEnumeracion()), new HashSet<>())
                    : actual;
            // El tamaño se lee dentro del compute: el Set solo se toca con el lock de la clave.
            if (vigente.claves().size() <= props.distintos()) {
                vigente.claves().add(riotIdNormalizado);
            }
            cantidad[0] = vigente.claves().size();
            return vigente;
        });
        if (cantidad[0] <= props.distintos()) {
            return 0;
        }
        Instant hasta = ahora.plus(props.bloqueo());
        bloqueos.put(ip, hasta);
        distintos.remove(ip);
        return segundosHasta(ahora, hasta);
    }

    /**
     * Borra las ventanas vencidas cada 1000 llamadas o al llegar al tope de claves, y como mucho una
     * vez por segundo: recorrer los mapas en cada petición sería un costo de CPU provocable.
     */
    private void purgarSiHaceFalta() {
        if (llamadas.incrementAndGet() % 1000 != 0 && ventanas.size() < props.maxClaves()) {
            return;
        }
        Instant ahora = reloj.instant();
        Instant ultima = ultimaPurga.get();
        if (ahora.isBefore(ultima.plusSeconds(1)) || !ultimaPurga.compareAndSet(ultima, ahora)) {
            return;
        }
        ventanas.values().removeIf(v -> !ahora.isBefore(v.fin()));
        distintos.values().removeIf(d -> !ahora.isBefore(d.fin()));
        bloqueos.values().removeIf(hasta -> !ahora.isBefore(hasta));
    }

    private static long segundosHasta(Instant ahora, Instant fin) {
        return Math.max(1, (Duration.between(ahora, fin).toMillis() + 999) / 1000);
    }
}
