package com.genlol.api.limites;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/** IP real del cliente según la configuración de proxies confiables ({@code genlol.limites.saltos-proxy}). */
@Component
public class ClienteIp {

    private final int saltos;

    ClienteIp(LimitesProperties props) {
        this.saltos = props.saltosProxy();
    }

    public String de(HttpServletRequest pedido) {
        return IpCliente.de(pedido, saltos);
    }
}
