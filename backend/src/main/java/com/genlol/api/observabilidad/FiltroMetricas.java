package com.genlol.api.observabilidad;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Protege {@code /metrics}: solo con {@code Authorization: Bearer <METRICS_TOKEN>}. Sin token
 * configurado, o con uno incorrecto, responde 404 (no revela que existe).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 15)
class FiltroMetricas extends OncePerRequestFilter {

    private final byte[] esperado;

    FiltroMetricas(@Value("${genlol.metricas.token:}") String token) {
        this.esperado = token.isBlank() ? null : ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest pedido) {
        String ruta = pedido.getRequestURI();
        return !(ruta.equals("/metrics") || ruta.startsWith("/metrics/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        String recibido = pedido.getHeader(HttpHeaders.AUTHORIZATION);
        boolean valido = esperado != null && recibido != null
                && MessageDigest.isEqual(esperado, recibido.getBytes(StandardCharsets.UTF_8));
        if (!valido) {
            respuesta.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        cadena.doFilter(pedido, respuesta);
    }
}
