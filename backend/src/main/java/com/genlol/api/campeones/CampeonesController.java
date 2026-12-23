package com.genlol.api.campeones;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

import org.springframework.http.CacheControl;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Estadísticas de campeón (KAN-106). Los errores salen como problem+json desde {@code ErroresApi}. */
@RestController
class CampeonesController {

    private final EstadisticasService servicio;

    CampeonesController(EstadisticasService servicio) {
        this.servicio = servicio;
    }

    /**
     * {@code GET /campeones/{id}/estadisticas?rol=MIDDLE&tier=GOLD&region=la2}: partidas, victorias y winrate
     * del campeón en Ranked Solo/Duo, más sus runas, hechizos, prioridad de habilidades e ítems más jugados, sobre
     * las Partidas guardadas y la Muestra Apex. Todos los filtros son opcionales; sin {@code rol} se aplica la
     * posición más jugada. Los números salen de la base y no esperan a la API de Riot; para reconocer los ítems
     * completos, sin una copia del catálogo en memoria la respuesta puede esperar a Data Dragon hasta 5 segundos.
     * Con filtros válidos, el pedido puede disparar en segundo plano el ciclo que alimenta la muestra.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "429", description = "LIMITE_EXCEDIDO (con Retry-After)", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/campeones/{id}/estadisticas")
    ResponseEntity<Estadisticas> estadisticas(@PathVariable String id, @RequestParam(required = false) String rol,
            @RequestParam(required = false) String tier, @RequestParam(required = false) String region) {
        var estadisticas = servicio.estadisticas(Filtros.de(id, rol, tier, region));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(estadisticas);
    }
}
