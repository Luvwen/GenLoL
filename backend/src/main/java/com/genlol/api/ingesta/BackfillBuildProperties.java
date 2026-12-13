package com.genlol.api.ingesta;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Backfill de la build (KAN-69).
 *
 * @param presupuestoPorMinuto pedidos a Match-V5 por minuto (cada Partida usa dos), por debajo del
 *                             límite de la key para dejar margen al tráfico de usuarios
 * @param lote                 Partidas por tanda leída de la base
 */
@Validated
@ConfigurationProperties("genlol.backfill-build")
public record BackfillBuildProperties(
        @Min(1) @Max(1000) int presupuestoPorMinuto,
        @Min(1) @Max(500) int lote) {
}
