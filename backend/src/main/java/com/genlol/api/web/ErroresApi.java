package com.genlol.api.web;

import com.genlol.api.ingesta.IngestaException;
import com.genlol.api.lectura.PartidaNoEncontradaException;
import com.genlol.api.riot.RiotIdInvalidoException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Errores de la API como problem+json (RFC 9457) con mensajes genéricos: nunca el detalle de Riot,
 * de la base ni stacktraces. Los errores propios de Spring MVC (405, 404 de ruta, 415...) los
 * resuelve {@link ResponseEntityExceptionHandler}, también como problem+json.
 */
@RestControllerAdvice
class ErroresApi extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ErroresApi.class);
    private static final long REINTENTO_SEGUNDOS = 60;

    @ExceptionHandler({ParametroInvalidoException.class, RiotIdInvalidoException.class})
    ResponseEntity<ProblemDetail> invalido(RuntimeException e) {
        return respuesta(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO", e.getMessage(), null);
    }

    @ExceptionHandler(IngestaException.PerfilNoEncontrado.class)
    ResponseEntity<ProblemDetail> noEncontrado() {
        return respuesta(HttpStatus.NOT_FOUND, "PERFIL_NO_ENCONTRADO", "No encontramos ese Perfil", null);
    }

    @ExceptionHandler(PartidaNoEncontradaException.class)
    ResponseEntity<ProblemDetail> partidaNoEncontrada() {
        return respuesta(HttpStatus.NOT_FOUND, "PARTIDA_NO_ENCONTRADA", "No encontramos esa Partida", null);
    }

    @ExceptionHandler(IngestaException.EnEspera.class)
    ResponseEntity<ProblemDetail> enEspera(IngestaException.EnEspera e) {
        return respuesta(HttpStatus.TOO_MANY_REQUESTS, "EN_ESPERA", "Esperá un momento antes de volver a actualizar", e.segundos());
    }

    @ExceptionHandler(IngestaException.Reintentable.class)
    ResponseEntity<ProblemDetail> reintentable(IngestaException.Reintentable e) {
        if (e.motivo() == IngestaException.Reintentable.Motivo.RIOT) {
            return respuesta(HttpStatus.BAD_GATEWAY, "RIOT_NO_DISPONIBLE", "Riot no respondió, probá de nuevo en un rato", REINTENTO_SEGUNDOS);
        }
        log.warn("Servicio no disponible ({})", e.motivo());
        return respuesta(HttpStatus.SERVICE_UNAVAILABLE, "SERVICIO_OCUPADO", "Servicio ocupado, probá de nuevo en un rato", REINTENTO_SEGUNDOS);
    }

    /** Errores propios de Spring MVC (parámetro mal tipado, ruta inexistente, 405...): también con codigo. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> respuesta = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (respuesta != null && respuesta.getBody() instanceof ProblemDetail problema && statusCode.value() == 400) {
            // Spring repite el valor recibido ("Failed to convert 'pagina' with value: '...'"): sin eco.
            problema.setDetail("Parámetro inválido");
        }
        if (respuesta != null && respuesta.getBody() instanceof ProblemDetail problema
                && (problema.getProperties() == null || !problema.getProperties().containsKey("codigo"))) {
            problema.setProperty("codigo", switch (statusCode.value()) {
                case 400 -> "PARAMETRO_INVALIDO";
                case 404 -> "RECURSO_NO_ENCONTRADO";
                case 405 -> "METODO_NO_PERMITIDO";
                default -> "ERROR_HTTP";
            });
        }
        return respuesta;
    }

    /** Cualquier otro error: 500 genérico; el detalle va solo al log. */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> inesperado(Exception e) {
        // Sin el mensaje ni el stacktrace: pueden traer datos (p. ej. "Key (puuid)=(...)" de Postgres).
        Throwable raiz = e;
        while (raiz.getCause() != null && raiz.getCause() != raiz) {
            raiz = raiz.getCause();
        }
        log.error("Error inesperado en la API: {} (causa raíz: {})", e.getClass().getName(), raiz.getClass().getName());
        return respuesta(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Ocurrió un error, probá de nuevo en un rato", null);
    }

    /** @param codigo código estable para el frontend; el detalle es texto para mostrar y puede cambiar */
    private static ResponseEntity<ProblemDetail> respuesta(HttpStatus estado, String codigo, String detalle,
            Long reintentoSegundos) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(estado, detalle);
        problema.setProperty("codigo", codigo);
        var builder = ResponseEntity.status(estado);
        if (reintentoSegundos != null) {
            builder.header(HttpHeaders.RETRY_AFTER, Long.toString(reintentoSegundos));
        }
        return builder.body(problema);
    }
}
