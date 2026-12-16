package com.genlol.api.leaderboard;

import java.util.Locale;
import java.util.Optional;

import com.genlol.api.apex.ApexSnapshotService;
import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.web.ParametroInvalidoException;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

import org.springframework.http.CacheControl;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Leaderboard Apex paginado (KAN-91). Los errores salen como problem+json desde {@code ErroresApi}. */
@RestController
class LeaderboardController {

    static final int PAGINA_MAXIMA = 999;

    private final ApexSnapshotService apex;

    LeaderboardController(ApexSnapshotService apex) {
        this.apex = apex;
    }

    /**
     * {@code GET /leaderboard?cola=solo&region=la2&pagina=0}: 100 jugadores por página, del mejor al peor de
     * la cola (Solo/Duo por defecto). Sin {@code region}, las cuatro regiones del snapshot mezcladas. No
     * espera a Riot: sirve lo publicado y dispara el refresco en segundo plano.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "429", description = "LIMITE_EXCEDIDO (con Retry-After)", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/leaderboard")
    ResponseEntity<Respuestas.Leaderboard> leaderboard(@RequestParam(defaultValue = "solo") String cola,
            @RequestParam(required = false) String region, @RequestParam(defaultValue = "0") int pagina) {
        ColaApex colaApex = cola(cola);
        Optional<Plataforma> plataforma = region(region);
        validarPagina(pagina);
        var datos = apex.leaderboard(colaApex, plataforma, pagina);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Respuestas.de(colaApex, plataforma.map(Plataforma::codigo).orElse(null), pagina, datos));
    }

    static ColaApex cola(String valor) {
        return switch (valor.toLowerCase(Locale.ROOT)) {
            case "solo" -> ColaApex.SOLO;
            case "flex" -> ColaApex.FLEX;
            default -> throw new ParametroInvalidoException("Cola inválida: use solo o flex");
        };
    }

    static Optional<Plataforma> region(String valor) {
        if (valor == null || valor.isBlank()) {
            return Optional.empty();
        }
        Plataforma plataforma = Plataforma.desdeCodigo(valor)
                .filter(ApexSnapshotService.REGIONES_APEX::contains)
                .orElseThrow(() -> new ParametroInvalidoException("Región inválida"));
        return Optional.of(plataforma);
    }

    static void validarPagina(int pagina) {
        if (pagina < 0 || pagina > PAGINA_MAXIMA) {
            throw new ParametroInvalidoException("La página debe estar entre 0 y " + PAGINA_MAXIMA);
        }
    }
}
