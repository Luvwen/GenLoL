package com.genlol.api.ingesta;

import java.time.Instant;

import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.genlol.api.web.ParametroInvalidoException;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Actualización a demanda: el botón "Actualizar" del Perfil (KAN-14). */
@RestController
class ActualizacionController {

    record Respuesta(int partidasNuevas, Instant proximaActualizacion) {
    }

    private final ActualizacionService actualizacion;

    ActualizacionController(ActualizacionService actualizacion) {
        this.actualizacion = actualizacion;
    }

    /**
     * {@code POST /perfiles/la2/Nombre-TAG/actualizar}. 200 con las Partidas nuevas y la próxima
     * Actualización permitida; 400, 404, 429 (con Retry-After), 502 o 503 con problem+json.
     */
    @PostMapping("/perfiles/{region}/{riotId}/actualizar")
    Respuesta actualizar(@PathVariable String region, @PathVariable String riotId) {
        Plataforma plataforma = Plataforma.desdeCodigo(region)
                .orElseThrow(() -> new ParametroInvalidoException("Región desconocida"));
        var resultado = actualizacion.actualizar(plataforma, RiotId.parsearRuta(riotId));
        return new Respuesta(resultado.partidasNuevas(), resultado.proximaActualizacion());
    }
}
