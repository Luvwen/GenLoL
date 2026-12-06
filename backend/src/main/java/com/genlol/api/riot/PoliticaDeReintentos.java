package com.genlol.api.riot;

import java.time.Duration;
import java.util.function.DoubleSupplier;

/** Cuánto esperar antes de cada reintento: Retry-After para 429, backoff exponencial con jitter para el resto. */
class PoliticaDeReintentos {

    private final Duration backoffInicial;
    private final Duration backoffMaximo;
    private final Duration esperaMaxima429;
    private final DoubleSupplier azar;

    PoliticaDeReintentos(Duration backoffInicial, Duration backoffMaximo, Duration esperaMaxima429, DoubleSupplier azar) {
        this.backoffInicial = backoffInicial;
        this.backoffMaximo = backoffMaximo;
        this.esperaMaxima429 = esperaMaxima429;
        this.azar = azar;
    }

    /**
     * Backoff del intento {@code n} (0 = primer reintento): {@code inicial * 2^n}, con tope, y un
     * jitter que lo deja entre el 50 % y el 100 % de ese valor.
     */
    Duration backoff(int n) {
        long base = backoffInicial.toMillis() << Math.min(n, 20);
        long tope = Math.min(base, backoffMaximo.toMillis());
        long conJitter = (long) (tope * (0.5 + azar.getAsDouble() * 0.5));
        return Duration.ofMillis(conJitter);
    }

    /** Espera para un 429: los segundos de Retry-After (con tope) o, si no viene, el backoff. */
    Duration espera429(String retryAfter, int n) {
        if (retryAfter != null) {
            try {
                long segundos = Long.parseLong(retryAfter.strip());
                if (segundos >= 0) {
                    Duration espera = Duration.ofSeconds(segundos);
                    return espera.compareTo(esperaMaxima429) > 0 ? esperaMaxima429 : espera;
                }
            } catch (NumberFormatException ignorado) {
                // Retry-After con fecha HTTP o inválido: se usa el backoff.
            }
        }
        return backoff(n);
    }
}
