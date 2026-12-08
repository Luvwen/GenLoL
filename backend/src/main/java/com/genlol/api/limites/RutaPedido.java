package com.genlol.api.limites;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Ruta de la petición tal como la ve Spring MVC: decodificada, normalizada y sin parámetros de
 * ruta ({@code ;x=1}). Los filtros de seguridad deciden sobre esta y nunca sobre
 * {@code getRequestURI()}: la URI cruda permite esquivarlos con {@code /%6Detrics} o
 * {@code /perfiles;a=b/...}, que MVC igual atiende.
 */
public final class RutaPedido {

    private RutaPedido() {
    }

    public static String de(HttpServletRequest pedido) {
        String servlet = pedido.getServletPath();
        String info = pedido.getPathInfo();
        return (servlet == null ? "" : servlet) + (info == null ? "" : info);
    }
}
