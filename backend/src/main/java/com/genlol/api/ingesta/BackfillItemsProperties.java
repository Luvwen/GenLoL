package com.genlol.api.ingesta;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Backfill de ítems, runas y hechizos (KAN-60).
 *
 * @param presupuestoPorMinuto pedidos a Match-V5 por minuto, por debajo del límite de la key para
 *                             dejar margen al tráfico de usuarios (la development key permite 100
 *                             cada 2 minutos por cluster)
 * @param lote                 Partidas por tanda leída de la base
 */
@Validated
@ConfigurationProperties("genlol.backfill-items")
public record BackfillItemsProperties(
        @Min(1) @Max(1000) int presupuestoPorMinuto,
        @Min(1) @Max(500) int lote) {
}
