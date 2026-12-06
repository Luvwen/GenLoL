package com.genlol.api.config;

import java.util.List;
import java.util.Map;

/**
 * Verifica al arrancar que estén todas las variables de entorno obligatorias,
 * para fallar con un mensaje claro en lugar de un error de conexión críptico.
 */
public final class RequiredEnvironment {

    static final List<String> VARIABLES =
            List.of("DB_URL", "DB_USERNAME", "DB_PASSWORD", "RIOT_API_KEY", "FRONTEND_ORIGINS");

    private RequiredEnvironment() {
    }

    public static void verify(Map<String, String> env) {
        List<String> missing = VARIABLES.stream()
                .filter(name -> env.get(name) == null || env.get(name).isBlank())
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Faltan variables de entorno obligatorias: " + String.join(", ", missing)
                            + ". Ver .env.example y docs/setup.md.");
        }
    }
}
