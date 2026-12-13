package com.genlol.api.riot;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Respuesta con un tope de bytes (KAN-69): al pasarlo se corta la lectura, así una respuesta enorme
 * no agota la memoria de la instancia. Cuenta lo leído, porque la cabecera de largo puede faltar.
 */
record CuerpoAcotado(ClientHttpResponse original, long maximo) implements ClientHttpResponse {

    /** Aparte de las demás fallas de lectura: no es un corte de red y reintentar no sirve. */
    static final class DemasiadoGrande extends IOException {
        DemasiadoGrande() {
            super("respuesta demasiado grande");
        }
    }

    @Override
    public InputStream getBody() throws IOException {
        return new FilterInputStream(original.getBody()) {

            private long leidos;

            @Override
            public int read() throws IOException {
                int b = super.read();
                contar(b < 0 ? 0 : 1);
                return b;
            }

            @Override
            public int read(byte[] destino, int desde, int largo) throws IOException {
                int n = super.read(destino, desde, largo);
                contar(Math.max(n, 0));
                return n;
            }

            private void contar(int n) throws IOException {
                leidos += n;
                if (leidos > maximo) {
                    throw new DemasiadoGrande();
                }
            }
        };
    }

    @Override
    public HttpStatusCode getStatusCode() throws IOException {
        return original.getStatusCode();
    }

    @Override
    public String getStatusText() throws IOException {
        return original.getStatusText();
    }

    @Override
    public HttpHeaders getHeaders() {
        return original.getHeaders();
    }

    @Override
    public void close() {
        original.close();
    }
}
