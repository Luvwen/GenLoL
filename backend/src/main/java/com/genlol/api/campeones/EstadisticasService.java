package com.genlol.api.campeones;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import com.genlol.api.apex.ApexResumenService;
import com.genlol.api.modelo.Rol;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Estadísticas de un campeón, calculadas al leer y guardadas un rato en memoria (ADR 0007). Cada pedido válido
 * dispara además, sin esperarlo, el ciclo del Resumen Apex, que alimenta la Muestra Apex (KAN-111, ADR 0008).
 */
@Service
class EstadisticasService {

    private static final Logger log = LoggerFactory.getLogger(EstadisticasService.class);

    /** Freno en memoria: como mucho un intento de disparo en este lapso, para no ir a la base en cada pedido. */
    static final Duration FRENO_DISPARO = Duration.ofSeconds(10);

    private final CampeonesRepositorio repositorio;
    private final CacheConVencimiento<Filtros, Estadisticas> cache;
    private final Clock reloj;
    private final Runnable disparo;
    private final Executor ejecutor;
    private final AtomicReference<Instant> proximoDisparo = new AtomicReference<>(Instant.MIN);

    @Autowired
    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props, ApexResumenService resumen) {
        this(repositorio, props, Clock.systemUTC(), resumen::calcularSiCorresponde,
                Executors.newVirtualThreadPerTaskExecutor());
    }

    /** Sin disparo del ciclo. */
    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props, Clock reloj) {
        this(repositorio, props, reloj, null, null);
    }

    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props, Clock reloj,
            Runnable disparo, Executor ejecutor) {
        this.repositorio = repositorio;
        this.cache = new CacheConVencimiento<>(props.maximo(), props.ttl(), reloj);
        this.reloj = reloj;
        this.disparo = disparo;
        this.ejecutor = ejecutor;
    }

    @PreDestroy
    void cerrar() {
        if (ejecutor instanceof ExecutorService servicio) {
            servicio.shutdownNow();
        }
    }

    /** Sin Partidas en ningún Rol no se guarda: así ids inventados no desplazan entradas útiles. */
    Estadisticas estadisticas(Filtros filtros) {
        disparar();
        return cache.obtener(filtros, () -> repositorio.enLaMismaFoto(() -> calcular(filtros)),
                e -> e.posiciones().stream().anyMatch(p -> p.partidas() > 0));
    }

    /** Las filas del Rol aplicado se leen solo si hay Partidas en él. */
    private Estadisticas calcular(Filtros filtros) {
        Map<Rol, Conteo> porRol = repositorio.porRol(filtros.campeonId(), filtros.tier(), filtros.region());
        Rol rol = CalculoEstadisticas.rolAplicado(filtros, porRol);
        AcumuladorBloques bloques = new AcumuladorBloques();
        if (rol != null && porRol.getOrDefault(rol, Conteo.CERO).partidas() > 0) {
            repositorio.filas(filtros.campeonId(), rol, filtros.tier(), filtros.region(), bloques);
        }
        return CalculoEstadisticas.calcular(filtros, porRol, bloques);
    }

    /** En otro hilo y sin que ninguna falla llegue a la respuesta. */
    private void disparar() {
        if (disparo == null) {
            return;
        }
        Instant ahora = reloj.instant();
        Instant proximo = proximoDisparo.get();
        if (ahora.isBefore(proximo) || !proximoDisparo.compareAndSet(proximo, ahora.plus(FRENO_DISPARO))) {
            return;
        }
        try {
            ejecutor.execute(disparo);
        } catch (RuntimeException e) {
            log.warn("No se pudo disparar el ciclo de la Muestra Apex: {}", e.getClass().getSimpleName());
        }
    }
}
