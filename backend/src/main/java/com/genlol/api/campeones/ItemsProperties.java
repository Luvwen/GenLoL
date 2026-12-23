package com.genlol.api.campeones;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Catálogo de ítems de Data Dragon ({@code genlol.campeones.items}, KAN-108). Es un host aparte de la API de Riot:
 * no usa su clave ni su cliente.
 *
 * @param urlBase         solo Data Dragon por https, o {@code http://localhost:puerto} en tests
 * @param vigencia        cuánto vale una copia descargada antes de pedirla de nuevo
 * @param plazo           tiempo máximo de la descarga entera (versiones e ítems)
 * @param esperaTrasFallo cuánto se espera para reintentar después de un fallo
 * @param tope            tamaño máximo de cada respuesta
 */
@Validated
@ConfigurationProperties("genlol.campeones.items")
record ItemsProperties(
        @NotNull @Pattern(regexp = "https://ddragon\\.leagueoflegends\\.com|http://localhost:\\d{1,5}") String urlBase,
        @NotNull @DurationMin(seconds = 1) Duration vigencia, @NotNull @DurationMin(millis = 1) Duration plazo,
        @NotNull @DurationMin(millis = 0) Duration esperaTrasFallo, @NotNull DataSize tope) {
}
