package com.genlol.api.ingesta;

import java.time.Duration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param partidasIniciales     cuántas Partidas trae la primera búsqueda
 * @param importacionesSimultaneas tope de importaciones en paralelo (cuidan la cuota de Riot)
 * @param esperaPorTurno        cuánto espera una importación a que se libere un lugar antes de fallar
 * @param ttlNoEncontrado       cuánto se recuerda que un Riot ID no existe, para no volver a preguntar
 * @param cooldown              tiempo mínimo entre Actualizaciones exitosas de un Perfil
 * @param cooldownFallo         tiempo mínimo para reintentar tras una Actualización fallida
 * @param actualizacionesPorMinuto tope global de Actualizaciones por minuto (cuida la cuota de Riot)
 * @param ventanaInvocador      tiempo mínimo entre consultas de ícono y nivel (Summoner-v4) de un Perfil
 */
@Validated
@ConfigurationProperties("genlol.ingesta")
public record IngestaProperties(
        @Min(1) @Max(100) int partidasIniciales,
        @Min(1) @Max(10) int importacionesSimultaneas,
        @NotNull Duration esperaPorTurno,
        @NotNull Duration ttlNoEncontrado,
        @NotNull Duration cooldown,
        @NotNull Duration cooldownFallo,
        @Min(1) @Max(100) int actualizacionesPorMinuto,
        @NotNull Duration ventanaInvocador) {
}
