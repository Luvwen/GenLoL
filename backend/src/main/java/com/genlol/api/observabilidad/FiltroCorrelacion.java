package com.genlol.api.observabilidad;

import com.genlol.api.limites.ClienteIp;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Id de correlación por petición ({@code requestId} en el MDC y la cabecera X-Request-Id) y una
 * línea de acceso por petición sin PII: la ruta va como plantilla ({@code /perfiles/{region}/{riotId}},
 * nunca la URL real, que lleva el Riot ID) y la IP como seudónimo.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class FiltroCorrelacion extends OncePerRequestFilter {

    static final String CABECERA = "X-Request-Id";
    private static final Pattern ID_VALIDO = Pattern.compile("^[A-Za-z0-9-]{8,64}$");
    private static final Logger acceso = LoggerFactory.getLogger("genlol.acceso");

    private final ClienteIp clienteIp;
    private final Alertas alertas;

    FiltroCorrelacion(ClienteIp clienteIp, Alertas alertas) {
        this.clienteIp = clienteIp;
        this.alertas = alertas;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        String recibido = pedido.getHeader(CABECERA);
        String id = recibido != null && ID_VALIDO.matcher(recibido).matches()
                ? recibido
                : UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        MDC.put("requestId", id);
        respuesta.setHeader(CABECERA, id);
        long inicio = System.nanoTime();
        try {
            cadena.doFilter(pedido, respuesta);
        } finally {
            if (!"/health".equals(pedido.getRequestURI())) {
                Object plantilla = pedido.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                acceso.info("{} {} -> {} en {} ms (cliente {})", pedido.getMethod(),
                        plantilla == null ? "(sin ruta)" : plantilla, respuesta.getStatus(),
                        (System.nanoTime() - inicio) / 1_000_000, Privacidad.seudonimo(clienteIp.de(pedido)));
            }
            alertas.evaluarSiToca();
            MDC.remove("requestId");
        }
    }
}
