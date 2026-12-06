package com.genlol.api.observabilidad;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Alertas mínimas (KAN-25): cada intervalo compara los contadores con la lectura anterior y, si
 * pasan el umbral, deja una línea {@code ALERTA} en nivel ERROR y suma {@code genlol.alertas}. El
 * canal de aviso (mail, chat) se engancha a esas líneas o a la métrica.
 *
 * <p>Sin jobs programados (decisión del proyecto: plan gratis, la API se duerme): se evalúa a
 * demanda, como mucho una vez por intervalo, desde las peticiones. Sin tráfico no hay nada que vigilar.
 */
@Component
class Alertas {

    enum Tipo {
        ERRORES_5XX, ACTUALIZACIONES_FALLIDAS
    }

    private static final Logger log = LoggerFactory.getLogger(Alertas.class);

    private final MeterRegistry registro;
    private final AlertasProperties props;
    private final Clock reloj;
    private final Map<Tipo, Double> anterior = new EnumMap<>(Tipo.class);
    private final Map<Tipo, Instant> ultimaAlerta = new EnumMap<>(Tipo.class);
    private final AtomicReference<Instant> proxima;

    @Autowired
    Alertas(MeterRegistry registro, AlertasProperties props) {
        this(registro, props, Clock.systemUTC());
    }

    Alertas(MeterRegistry registro, AlertasProperties props, Clock reloj) {
        this.registro = registro;
        this.props = props;
        this.reloj = reloj;
        this.proxima = new AtomicReference<>(reloj.instant().plus(props.intervalo()));
        anterior.put(Tipo.ERRORES_5XX, errores5xx());
        anterior.put(Tipo.ACTUALIZACIONES_FALLIDAS, actualizacionesFallidas());
    }

    /** Barato en cada petición: evalúa solo si ya pasó el intervalo, y un solo hilo a la vez. */
    void evaluarSiToca() {
        Instant ahora = reloj.instant();
        Instant toca = proxima.get();
        if (ahora.isBefore(toca) || !proxima.compareAndSet(toca, ahora.plus(props.intervalo()))) {
            return;
        }
        synchronized (this) {
            evaluar();
        }
    }

    void evaluar() {
        revisar(Tipo.ERRORES_5XX, errores5xx(), props.errores5xx(), "errores 5xx");
        revisar(Tipo.ACTUALIZACIONES_FALLIDAS, actualizacionesFallidas(), props.actualizacionesFallidas(),
                "Actualizaciones fallidas");
    }

    private void revisar(Tipo tipo, double total, int umbral, String que) {
        double nuevos = total - anterior.getOrDefault(tipo, 0d);
        anterior.put(tipo, total);
        if (nuevos < umbral) {
            return;
        }
        Instant ahora = reloj.instant();
        Instant ultima = ultimaAlerta.get(tipo);
        if (ultima != null && ahora.isBefore(ultima.plus(props.silencio()))) {
            return;
        }
        ultimaAlerta.put(tipo, ahora);
        registro.counter("genlol.alertas", "tipo", tipo.name()).increment();
        log.error("ALERTA {}: {} {} en los últimos {} s (umbral {})", tipo, (long) nuevos, que,
                props.intervalo().toSeconds(), umbral);
    }

    private double errores5xx() {
        return registro.find("http.server.requests").timers().stream()
                .filter(t -> {
                    String estado = t.getId().getTag("status");
                    return estado != null && estado.startsWith("5");
                })
                .mapToDouble(Timer::count)
                .sum();
    }

    private double actualizacionesFallidas() {
        return registro.find("genlol.actualizaciones").tag("resultado", "fallo").counters().stream()
                .mapToDouble(Counter::count)
                .sum();
    }
}
