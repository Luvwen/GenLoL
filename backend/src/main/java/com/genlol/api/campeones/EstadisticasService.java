package com.genlol.api.campeones;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import com.genlol.api.apex.ApexResumenService;
import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

/**
 * Estadísticas de un campeón, calculadas al leer y guardadas un rato en memoria (ADR 0007). Cada pedido válido
 * dispara además, sin esperarlo, el ciclo del Resumen Apex, que alimenta la Muestra Apex (KAN-111, ADR 0008).
 */
@Service
class EstadisticasService {

    private static final Logger log = LoggerFactory.getLogger(EstadisticasService.class);

    /** Freno en memoria: como mucho un intento de disparo en este lapso, para no ir a la base en cada pedido. */
    static final Duration FRENO_DISPARO = Duration.ofSeconds(10);

    /** Todas las combinaciones de tier y región, con "todos" incluido: ninguna desplaza a otra. */
    private static final int CORTES = (Tier.values().length + 1) * (Plataforma.values().length + 1);

    /** Lo único que distingue a un {@link Universo}: no depende del campeón pedido. */
    private record Corte(Tier tier, Plataforma region) {
    }

    private final CampeonesRepositorio repositorio;
    private final CacheConVencimiento<Filtros, Estadisticas> cache;
    private final CacheConVencimiento<Corte, Universo> universos;
    private final Clock reloj;
    private final Supplier<Optional<CatalogoItems>> catalogo;
    private final Runnable disparo;
    private final Executor ejecutor;
    private final AtomicReference<Instant> proximoDisparo = new AtomicReference<>(Instant.MIN);

    @Autowired
    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props,
            CatalogoItemsService catalogo, ApexResumenService resumen) {
        this(repositorio, props, catalogo::actual, Clock.systemUTC(), resumen::calcularSiCorresponde,
                Executors.newVirtualThreadPerTaskExecutor());
    }

    /** Sin disparo del ciclo. */
    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props,
            Supplier<Optional<CatalogoItems>> catalogo, Clock reloj) {
        this(repositorio, props, catalogo, reloj, null, null);
    }

    EstadisticasService(CampeonesRepositorio repositorio, CacheCampeonesProperties props,
            Supplier<Optional<CatalogoItems>> catalogo, Clock reloj, Runnable disparo, Executor ejecutor) {
        this.repositorio = repositorio;
        this.cache = new CacheConVencimiento<>(props.maximo(), props.ttl(), reloj);
        this.universos = new CacheConVencimiento<>(CORTES, props.ttl(), reloj);
        this.reloj = reloj;
        this.catalogo = catalogo;
        this.disparo = disparo;
        this.ejecutor = ejecutor;
    }

    @PreDestroy
    void cerrar() {
        if (ejecutor instanceof ExecutorService servicio) {
            servicio.shutdownNow();
        }
    }

    /**
     * Sin Partidas en ningún Rol no se guarda: así ids inventados no desplazan entradas útiles. Tampoco sin el
     * catálogo de ítems, para no dejar fija una respuesta incompleta. El pick rate, el ban rate y la categoría se
     * agregan después, desde un agregado común a todos los campeones que se guarda siempre: un id inventado no lo
     * vuelve a calcular. Si la base falla en ese agregado, salen como no disponibles y el resto de la respuesta no cambia.
     */
    Estadisticas estadisticas(Filtros filtros) {
        disparar();
        Estadisticas propias = cache.obtener(filtros, () -> {
            // Antes de abrir la transacción: nunca se espera a la red con la base tomada.
            CatalogoItems items = catalogo.get().orElse(null);
            return repositorio.enLaMismaFoto(() -> calcular(filtros, items));
        }, e -> e.items().completosDisponibles() && e.posiciones().stream().anyMatch(p -> p.partidas() > 0));
        Universo universo;
        try {
            universo = universos.obtener(new Corte(filtros.tier(), filtros.region()),
                    () -> repositorio.universo(filtros.tier(), filtros.region()), u -> true);
        } catch (DataAccessException | TransactionException e) {
            // Solo las fallas de la base: un error de programación tiene que verse.
            log.warn("Sin pick rate, ban rate ni categoría: falló el agregado ({})", e.getClass().getSimpleName());
            return propias.con(Presencia.NO_DISPONIBLE, Categoria.NO_DISPONIBLE);
        }
        return propias.con(Presencia.de(filtros.campeonId(), propias.rol(), universo),
                Categoria.de(filtros.campeonId(), propias.rol(), universo));
    }

    /** Las filas del Rol aplicado se leen solo si hay Partidas en él. */
    private Estadisticas calcular(Filtros filtros, CatalogoItems items) {
        Map<Rol, Conteo> porRol = repositorio.porRol(filtros.campeonId(), filtros.tier(), filtros.region());
        Rol rol = CalculoEstadisticas.rolAplicado(filtros, porRol);
        AcumuladorBloques bloques = new AcumuladorBloques(items);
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
