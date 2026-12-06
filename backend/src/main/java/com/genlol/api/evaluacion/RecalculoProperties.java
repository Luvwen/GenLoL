package com.genlol.api.evaluacion;

import java.time.Duration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param alIniciar       recalcular al arrancar la API si la Fórmula vigente tiene Partidas pendientes
 * @param lote            Partidas por lote (cada una en su propia transacción)
 * @param pausaEntreLotes respiro entre lotes, para no saturar la base
 */
@Validated
@ConfigurationProperties("genlol.evaluacion.recalculo")
public record RecalculoProperties(
        boolean alIniciar,
        @Min(1) @Max(1000) int lote,
        @NotNull Duration pausaEntreLotes) {
}
