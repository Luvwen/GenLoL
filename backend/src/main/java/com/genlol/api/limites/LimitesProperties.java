package com.genlol.api.limites;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Límites por IP ({@code genlol.limites}). Las ventanas son fijas de {@code ventana}; los topes,
 * peticiones por ventana.
 *
 * @param habilitado      apagado solo en tests que no los prueban
 * @param ventana         duración de cada ventana
 * @param general         tope para toda la API pública
 * @param busqueda        tope para el GET de un Perfil (puede importar y llamar a Riot)
 * @param actualizar      tope para el POST de Actualización
 * @param rangos          tope para el GET de rangos de los Participantes de una Partida (KAN-79, llama a Riot)
 * @param leaderboard     tope para el GET del leaderboard Apex (KAN-91): no llama a Riot, pero evita el scraping
 * @param campeones       tope para el GET de estadísticas de un campeón (KAN-106): agrega en la base
 * @param distintos       Riot IDs distintos buscados por IP en {@code ventanaEnumeracion} antes de bloquear
 * @param ventanaEnumeracion ventana para contar Riot IDs distintos
 * @param bloqueo         cuánto dura el bloqueo por enumeración
 * @param saltosProxy     proxies confiables delante de la API que agregan su entrada a X-Forwarded-For
 *                        (0 = usar la IP de la conexión). El cliente es la entrada número
 *                        {@code saltosProxy} contando desde la derecha: lo que el cliente mande a la
 *                        izquierda no se usa, así no se puede falsificar.
 * @param maxClaves       tope de IPs en memoria; al superarlo se purgan las ventanas vencidas
 */
@Validated
@ConfigurationProperties("genlol.limites")
public record LimitesProperties(
        boolean habilitado,
        @NotNull Duration ventana,
        @Min(1) int general,
        @Min(1) int busqueda,
        @Min(1) int actualizar,
        @Min(1) int rangos,
        @Min(1) int leaderboard,
        @Min(1) int campeones,
        @Min(1) int distintos,
        @NotNull Duration ventanaEnumeracion,
        @NotNull Duration bloqueo,
        @Min(0) @Max(5) int saltosProxy,
        @Min(100) int maxClaves) {
}
