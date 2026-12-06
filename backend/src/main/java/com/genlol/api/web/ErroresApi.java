package com.genlol.api.web;

import com.genlol.api.ingesta.IngestaException;
import com.genlol.api.riot.RiotIdInvalidoException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Errores de la API como problem+json (RFC 9457) con mensajes genéricos: nunca el detalle de Riot,
 * de la base ni stacktraces.
 */
@RestControllerAdvice
class ErroresApi {

    private static final Logger log = LoggerFactory.getLogger(ErroresApi.class);
    private static final long REINTENTO_SEGUNDOS = 60;

    @ExceptionHandler({ParametroInvalidoException.class, RiotIdInvalidoException.class})
    ResponseEntity<ProblemDetail> invalido(RuntimeException e) {
        return respuesta(HttpStatus.BAD_REQUEST, e.getMessage(), null);
    }

    @ExceptionHandler(IngestaException.PerfilNoEncontrado.class)
    ResponseEntity<ProblemDetail> noEncontrado() {
        return respuesta(HttpStatus.NOT_FOUND, "No encontramos ese Perfil", null);
    }

    @ExceptionHandler(IngestaException.EnEspera.class)
    ResponseEntity<ProblemDetail> enEspera(IngestaException.EnEspera e) {
        return respuesta(HttpStatus.TOO_MANY_REQUESTS, "Esperá un momento antes de volver a actualizar", e.segundos());
    }

    @ExceptionHandler(IngestaException.Reintentable.class)
    ResponseEntity<ProblemDetail> reintentable(IngestaException.Reintentable e) {
        if (e.motivo() == IngestaException.Reintentable.Motivo.RIOT) {
            return respuesta(HttpStatus.BAD_GATEWAY, "Riot no respondió, probá de nuevo en un rato", REINTENTO_SEGUNDOS);
        }
        log.warn("Servicio no disponible: {}", e.getMessage());
        return respuesta(HttpStatus.SERVICE_UNAVAILABLE, "Servicio ocupado, probá de nuevo en un rato", REINTENTO_SEGUNDOS);
    }

    private static ResponseEntity<ProblemDetail> respuesta(HttpStatus estado, String detalle, Long reintentoSegundos) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(estado, detalle);
        var builder = ResponseEntity.status(estado);
        if (reintentoSegundos != null) {
            builder.header(HttpHeaders.RETRY_AFTER, Long.toString(reintentoSegundos));
        }
        return builder.body(problema);
    }
}
