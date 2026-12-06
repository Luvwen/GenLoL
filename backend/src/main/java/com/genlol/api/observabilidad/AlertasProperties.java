package com.genlol.api.observabilidad;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Umbrales de alerta ({@code genlol.alertas}), evaluados cada {@code intervalo}.
 *
 * @param errores5xx            errores 5xx en el intervalo que disparan la alerta
 * @param actualizacionesFallidas Actualizaciones fallidas en el intervalo que disparan la alerta
 * @param silencio              tiempo mínimo entre dos alertas del mismo tipo
 */
@Validated
@ConfigurationProperties("genlol.alertas")
public record AlertasProperties(
        @NotNull Duration intervalo,
        @Min(1) int errores5xx,
        @Min(1) int actualizacionesFallidas,
        @NotNull Duration silencio) {
}
