package com.genlol.api.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.ingesta.IngestaException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/** Mapeo de errores a HTTP: códigos, Retry-After y cuerpos sin detalles internos. */
class ErroresApiTest {

    private final ErroresApi errores = new ErroresApi();

    private static IngestaException.Reintentable reintentable(IngestaException.Reintentable.Motivo motivo) {
        return new IngestaException.Reintentable(motivo, "detalle interno de " + motivo, new RuntimeException("SQLState 08006"));
    }

    @Test
    void riotEs502YLoPropioEs503ConRetryAfter() {
        assertThat(errores.reintentable(reintentable(IngestaException.Reintentable.Motivo.RIOT)).getStatusCode().value())
                .isEqualTo(502);
        for (var motivo : new IngestaException.Reintentable.Motivo[] {
                IngestaException.Reintentable.Motivo.BASE, IngestaException.Reintentable.Motivo.OCUPADO}) {
            var respuesta = errores.reintentable(reintentable(motivo));
            assertThat(respuesta.getStatusCode().value()).isEqualTo(503);
            assertThat(respuesta.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("60");
            assertThat(respuesta.getBody().getDetail()).doesNotContain("interno").doesNotContain("SQLState");
        }
    }

    @Test
    void unErrorInesperadoEs500Generico() {
        var respuesta = errores.inesperado(new IllegalStateException("password=secreto en la URL"));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(500);
        assertThat(respuesta.getBody().getDetail()).doesNotContain("secreto");
    }
}
