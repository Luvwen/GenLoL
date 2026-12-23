package com.genlol.api.campeones;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Caché LRU en memoria con vencimiento y un solo cálculo en vuelo por clave: quienes piden lo mismo a la
 * vez esperan ese cálculo. Los errores no se guardan y les llegan a todos como la excepción original.
 */
final class CacheConVencimiento<K, V> {

    private record Entrada<V>(V valor, Instant vence) {
    }

    private final Duration ttl;
    private final Clock reloj;
    /** Las dos estructuras se tocan solo con el lock de esta caché; el cálculo corre fuera de él. */
    private final Map<K, Entrada<V>> entradas;
    private final Map<K, CompletableFuture<V>> enVuelo = new HashMap<>();

    CacheConVencimiento(int maximo, Duration ttl, Clock reloj) {
        this.ttl = ttl;
        this.reloj = reloj;
        this.entradas = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, Entrada<V>> masVieja) {
                return size() > maximo;
            }
        };
    }

    /** @param guardar qué resultados vale la pena conservar; los demás se devuelven sin guardarse */
    V obtener(K clave, Supplier<V> calculo, Predicate<V> guardar) {
        CompletableFuture<V> futuro;
        boolean propio = false;
        synchronized (this) {
            Entrada<V> entrada = entradas.get(clave);
            if (entrada != null) {
                if (reloj.instant().isBefore(entrada.vence())) {
                    return entrada.valor();
                }
                entradas.remove(clave);
            }
            futuro = enVuelo.get(clave);
            if (futuro == null) {
                futuro = new CompletableFuture<>();
                enVuelo.put(clave, futuro);
                propio = true;
            }
        }
        return propio ? calcular(clave, futuro, calculo, guardar) : esperar(futuro);
    }

    private V calcular(K clave, CompletableFuture<V> futuro, Supplier<V> calculo, Predicate<V> guardar) {
        try {
            V valor = calculo.get();
            synchronized (this) {
                if (guardar.test(valor)) {
                    entradas.put(clave, new Entrada<>(valor, reloj.instant().plus(ttl)));
                }
                enVuelo.remove(clave);
            }
            futuro.complete(valor);
            return valor;
        } catch (Throwable error) {
            synchronized (this) {
                enVuelo.remove(clave);
            }
            futuro.completeExceptionally(error);
            throw error;
        }
    }

    private static <V> V esperar(CompletableFuture<V> futuro) {
        try {
            return futuro.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException original) {
                throw original;
            }
            if (e.getCause() instanceof Error original) {
                throw original;
            }
            throw e;
        }
    }
}
