package com.genlol.api.limites;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;

/** IP del cliente detrás de {@code saltos} proxies confiables (ver {@link LimitesProperties}). */
final class IpCliente {

    private static final Pattern IP = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

    private IpCliente() {
    }

    static String de(HttpServletRequest pedido, int saltos) {
        String conexion = pedido.getRemoteAddr();
        if (saltos == 0) {
            return conexion;
        }
        String cabecera = pedido.getHeader("X-Forwarded-For");
        if (cabecera == null || cabecera.isBlank()) {
            return conexion;
        }
        String[] entradas = cabecera.split(",");
        if (entradas.length < saltos) {
            return conexion;
        }
        String ip = entradas[entradas.length - saltos].strip();
        return IP.matcher(ip).matches() ? ip : conexion;
    }
}
