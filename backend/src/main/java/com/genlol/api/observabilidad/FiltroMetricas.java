package com.genlol.api.observabilidad;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import com.genlol.api.limites.RutaPedido;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;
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

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final byte[] esperado;

    FiltroMetricas(@Value("${genlol.metricas.token:}") String token) {
        this.esperado = token.isBlank() ? null : ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest pedido) {
        String ruta = RutaPedido.de(pedido);
        return !(ruta.equals("/metrics") || ruta.startsWith("/metrics/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        String recibido = pedido.getHeader(HttpHeaders.AUTHORIZATION);
        boolean valido = esperado != null && recibido != null
                && MessageDigest.isEqual(esperado, recibido.getBytes(StandardCharsets.UTF_8));
        if (!valido) {
            noEncontrado(pedido, respuesta);
            return;
        }
        cadena.doFilter(pedido, respuesta);
    }

    /** El mismo 404 problem+json que cualquier ruta inexistente (ErroresApi): no revela que existe. */
    private static void noEncontrado(HttpServletRequest pedido, HttpServletResponse respuesta) throws IOException {
        String ruta = RutaPedido.de(pedido);
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("detail", "No static resource " + ruta.substring(1) + ".");
        cuerpo.put("instance", pedido.getRequestURI());
        cuerpo.put("status", 404);
        cuerpo.put("title", "Not Found");
        cuerpo.put("type", "about:blank");
        cuerpo.put("codigo", "RECURSO_NO_ENCONTRADO");
        respuesta.setStatus(HttpServletResponse.SC_NOT_FOUND);
        respuesta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        respuesta.setCharacterEncoding("UTF-8");
        respuesta.getWriter().write(JSON.writeValueAsString(cuerpo));
    }
}
