package com.genlol.api.config;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuración propia de GenLoL. Los valores salen de variables de entorno
 * (ver .env.example); si falta alguno obligatorio, la app no arranca.
 */
@Validated
@ConfigurationProperties("genlol")
public record GenlolProperties(
        @Valid @NotNull(message = "falta RIOT_API_KEY") Riot riot,
        @Valid @NotNull(message = "falta FRONTEND_ORIGINS") Cors cors) {

    public record Riot(@NotBlank(message = "falta RIOT_API_KEY") String apiKey) {
        @Override
        public String toString() {
            return "Riot[apiKey=***]";
        }
    }

    public record Cors(
            @NotEmpty(message = "falta FRONTEND_ORIGINS")
            List<@Pattern(regexp = "^https?://[^*\\s,]+$",
                    message = "FRONTEND_ORIGINS solo admite orígenes exactos http(s)://host, sin comodines") String>
                    allowedOrigins) {
    }
}
