package com.genlol.api.riot;

import java.time.Duration;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Ajustes del cliente de Riot (valores por defecto en application.yml). Los límites por defecto
 * son los de la development key: 20 peticiones por segundo y 100 cada 2 minutos, por cluster.
 *
 * @param urlBase URL base; {@code {host}} se reemplaza por el cluster (americas, asia...)
 * @param esperaMaxima tope de espera por Retry-After o por turno del límite de tasa; más que eso falla rápido
 */
@Validated
@ConfigurationProperties("genlol.riot.cliente")
public record RiotClienteProperties(
        @NotNull @Pattern(regexp = "^https?://[^\\s]+$") String urlBase,
        @NotNull Duration timeoutConexion,
        @NotNull Duration timeoutLectura,
        @Min(0) @Max(5) int maxReintentos,
        @NotNull Duration backoffInicial,
        @NotNull Duration backoffMaximo,
        @NotNull Duration esperaMaxima,
        @NotEmpty List<@Valid @NotNull Limite> limites,
        @Min(1) int fallasParaAbrirCircuito,
        @NotNull Duration circuitoAbierto) {

    public record Limite(@Min(1) int solicitudes, @NotNull Duration ventana) {
    }
}
