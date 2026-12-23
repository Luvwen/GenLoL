package com.genlol.api.campeones;

import java.time.Duration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Caché en memoria de las estadísticas ({@code genlol.campeones.cache}).
 *
 * @param maximo entradas como mucho; al superarlo sale la usada hace más tiempo
 * @param ttl    cuánto vale un resultado
 */
@Validated
@ConfigurationProperties("genlol.campeones.cache")
record CacheCampeonesProperties(@Min(1) int maximo, @NotNull @DurationMin(seconds = 1) Duration ttl) {
}
