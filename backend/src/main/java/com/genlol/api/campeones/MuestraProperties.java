package com.genlol.api.campeones;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Muestra Apex ({@code genlol.campeones.muestra}, KAN-111).
 *
 * @param habilitado     en false no se guarda nada ni se piden cronologías
 * @param maximoPartidas tope de Partidas en la muestra
 * @param maximoBase     con la base entera en este tamaño o más, no se guarda
 */
@Validated
@ConfigurationProperties("genlol.campeones.muestra")
record MuestraProperties(boolean habilitado, @Min(0) int maximoPartidas, @NotNull DataSize maximoBase) {
}
