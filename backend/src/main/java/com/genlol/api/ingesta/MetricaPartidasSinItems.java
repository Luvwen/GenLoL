package com.genlol.api.ingesta;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Métrica {@code genlol.partidas.sin_items} (KAN-60): Partidas que se verían sin ítems en el
 * Historial. Tiene que dar 0; si sube, la ingesta dejó de guardar el equipamiento o falta correr el
 * backfill. La consulta recorre la tabla de Partidas: se cachea unos minutos para que leer la
 * métrica (o evaluar las alertas) no la repita en cada lectura.
 */
@Component
class MetricaPartidasSinItems {

    static final String NOMBRE = "genlol.partidas.sin_items";
    static final Duration VIGENCIA = Duration.ofMinutes(5);

    private static final Logger log = LoggerFactory.getLogger(MetricaPartidasSinItems.class);

    private final BackfillItemsRepositorio repositorio;
    private final Clock reloj;
    private Instant vence = Instant.MIN;
    private double ultimo = Double.NaN;

    @Autowired
    MetricaPartidasSinItems(BackfillItemsRepositorio repositorio, MeterRegistry registro) {
        this(repositorio, registro, Clock.systemUTC());
    }

    MetricaPartidasSinItems(BackfillItemsRepositorio repositorio, MeterRegistry registro, Clock reloj) {
        this.repositorio = repositorio;
        this.reloj = reloj;
        Gauge.builder(NOMBRE, this, MetricaPartidasSinItems::valor)
                .description("Partidas sin ítems, sin contar Remakes ni las que Riot ya no tiene")
                .register(registro);
    }

    synchronized double valor() {
        Instant ahora = reloj.instant();
        if (ahora.isBefore(vence)) {
            return ultimo;
        }
        try {
            ultimo = repositorio.contarSinItems();
            vence = ahora.plus(VIGENCIA);
        } catch (RuntimeException e) {
            // Sin base no hay dato: NaN sin cachear, se reintenta en la próxima lectura.
            log.warn("No se pudo contar las Partidas sin ítems: {}", e.getClass().getSimpleName());
            ultimo = Double.NaN;
        }
        return ultimo;
    }
}
