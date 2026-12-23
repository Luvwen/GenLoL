package com.genlol.api.campeones;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * El catálogo de ítems en memoria (KAN-108). Se descarga con el primer pedido, nunca al arrancar, y hay una sola
 * descarga en vuelo. Sin copia, los pedidos esperan esa descarga (como mucho el plazo); con una copia vencida la
 * reciben al instante y se refresca en segundo plano. Después de un fallo no se reintenta hasta pasar la espera
 * mínima: se devuelve la copia que haya o nada.
 */
@Service
class CatalogoItemsService {

    private static final Logger log = LoggerFactory.getLogger(CatalogoItemsService.class);

    /** Lo que se espera de más, sobre el plazo de la descarga, por si el hilo tarda en arrancar. */
    private static final Duration MARGEN = Duration.ofMillis(500);

    private final Supplier<CatalogoItems> descarga;
    private final String host;
    private final Duration vigencia;
    private final Duration espera;
    private final Duration plazo;
    private final Clock reloj;
    private final Executor ejecutor;

    /* Lo que sigue se toca solo con el lock de este objeto; la descarga corre fuera de él. */
    private CatalogoItems copia;
    private Instant vence = Instant.MIN;
    private Instant noAntes = Instant.MIN;
    private CompletableFuture<CatalogoItems> enVuelo;

    @Autowired
    CatalogoItemsService(ItemsProperties props) {
        this(new CatalogoItemsCliente(props.urlBase(), props.plazo(), props.tope().toBytes()),
                URI.create(props.urlBase()).getHost(), props, Clock.systemUTC(),
                Executors.newVirtualThreadPerTaskExecutor());
    }

    CatalogoItemsService(Supplier<CatalogoItems> descarga, String host, ItemsProperties props, Clock reloj,
            Executor ejecutor) {
        this.descarga = descarga;
        this.host = host;
        this.vigencia = props.vigencia();
        this.espera = props.esperaTrasFallo();
        this.plazo = props.plazo();
        this.reloj = reloj;
        this.ejecutor = ejecutor;
    }

    @PreDestroy
    void cerrar() throws Exception {
        if (ejecutor instanceof ExecutorService servicio) {
            servicio.shutdownNow();
        }
        if (descarga instanceof AutoCloseable cliente) {
            cliente.close();
        }
    }

    /** El catálogo disponible; vacío si no hay ninguno. Nunca falla. */
    Optional<CatalogoItems> actual() {
        CompletableFuture<CatalogoItems> pendiente;
        synchronized (this) {
            Instant ahora = reloj.instant();
            if (copia != null) {
                CatalogoItems vigente = copia;
                if (enVuelo == null && !ahora.isBefore(vence) && !ahora.isBefore(noAntes)) {
                    descargar();
                }
                return Optional.of(vigente);
            }
            if (enVuelo == null && ahora.isBefore(noAntes)) {
                return Optional.empty();
            }
            pendiente = enVuelo == null ? descargar() : enVuelo;
        }
        try {
            return Optional.ofNullable(pendiente.get(plazo.plus(MARGEN).toNanos(), TimeUnit.NANOSECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ExecutionException | TimeoutException e) {
            return Optional.empty();
        }
    }

    /** Con el lock tomado. El futuro se completa con nulo si la descarga falla. */
    private CompletableFuture<CatalogoItems> descargar() {
        var futuro = new CompletableFuture<CatalogoItems>();
        enVuelo = futuro;
        try {
            ejecutor.execute(() -> completar(futuro));
        } catch (RejectedExecutionException e) {
            enVuelo = null;
            futuro.complete(null);
        }
        return futuro;
    }

    private void completar(CompletableFuture<CatalogoItems> futuro) {
        CatalogoItems nuevo = null;
        try {
            nuevo = descarga.get();
        } catch (CatalogoItemsCliente.Fallo e) {
            avisar(e.estado(), e.tipo());
        } catch (Throwable e) {
            avisar(null, e.getClass().getSimpleName());
        }
        synchronized (this) {
            if (nuevo == null) {
                noAntes = reloj.instant().plus(espera);
            } else {
                copia = nuevo;
                vence = reloj.instant().plus(vigencia);
            }
            enVuelo = null;
        }
        futuro.complete(nuevo);
    }

    private void avisar(Integer estado, String tipo) {
        log.warn("No se pudo descargar el catálogo de ítems: host={} estado={} tipo={}", host, estado, tipo);
    }
}
