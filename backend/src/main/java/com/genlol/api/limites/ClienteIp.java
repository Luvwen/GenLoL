package com.genlol.api.limites;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * IP real del cliente según la configuración de proxies confiables ({@code genlol.limites.saltos-proxy}).
 * Se resuelve una vez por petición. Si hay proxies configurados pero la petición no trae su entrada
 * en X-Forwarded-For, se usa la IP de la conexión (la del proxy: todos compartirían límite), se
 * cuenta en {@code genlol.limites.ip_fallback} y se avisa como mucho una vez por minuto. Así se
 * detecta un {@code PROXY_SALTOS} mal configurado.
 */
@Component
public class ClienteIp {

    private static final Logger log = LoggerFactory.getLogger(ClienteIp.class);
    private static final String ATRIBUTO = ClienteIp.class.getName() + ".ip";

    private final int saltos;
    private final Counter fallback;
    private final Clock reloj;
    private final AtomicReference<Instant> proximoAviso = new AtomicReference<>(Instant.MIN);

    @Autowired
    ClienteIp(LimitesProperties props, MeterRegistry metricas) {
        this(props, metricas, Clock.systemUTC());
    }

    ClienteIp(LimitesProperties props, MeterRegistry metricas, Clock reloj) {
        this.saltos = props.saltosProxy();
        this.fallback = metricas.counter("genlol.limites.ip_fallback");
        this.reloj = reloj;
    }

    public String de(HttpServletRequest pedido) {
        Object resuelta = pedido.getAttribute(ATRIBUTO);
        if (resuelta instanceof String ip) {
            return ip;
        }
        String ip = IpCliente.desdeProxy(pedido, saltos);
        if (ip == null) {
            ip = pedido.getRemoteAddr();
            if (saltos > 0) {
                fallback.increment();
                avisar();
            }
        }
        pedido.setAttribute(ATRIBUTO, ip);
        return ip;
    }

    /** Clave para los límites: la IP, con IPv6 agrupada por /64. */
    public String clave(HttpServletRequest pedido) {
        return IpCliente.clave(de(pedido));
    }

    private void avisar() {
        Instant ahora = reloj.instant();
        Instant toca = proximoAviso.get();
        if (!ahora.isBefore(toca) && proximoAviso.compareAndSet(toca, ahora.plus(Duration.ofMinutes(1)))) {
            log.warn("Petición sin la entrada del proxy en X-Forwarded-For (saltos {}): se usa la IP de la "
                    + "conexión. Si se repite, revisar PROXY_SALTOS", saltos);
        }
    }
}
