package com.genlol.api.limites;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** IP del cliente detrás de {@code saltos} proxies confiables (ver {@link LimitesProperties}). */
final class IpCliente {

    private static final Pattern IP = Pattern.compile("^[0-9A-Fa-f:.]{2,45}$");

    private IpCliente() {
    }

    /** IP del cliente; si el proxy no la informó, la de la conexión. */
    static String de(HttpServletRequest pedido, int saltos) {
        String ip = desdeProxy(pedido, saltos);
        return ip == null ? pedido.getRemoteAddr() : ip;
    }

    /**
     * La entrada de X-Forwarded-For que agregó el primer proxy confiable, contando desde la
     * derecha; lo que el cliente mande a la izquierda se ignora.
     *
     * @return null si {@code saltos} es 0, o si la cabecera falta, es corta o es inválida
     */
    static String desdeProxy(HttpServletRequest pedido, int saltos) {
        if (saltos == 0) {
            return null;
        }
        String cabecera = pedido.getHeader("X-Forwarded-For");
        if (cabecera == null || cabecera.isBlank()) {
            return null;
        }
        String[] entradas = cabecera.split(",");
        if (entradas.length < saltos) {
            return null;
        }
        String ip = entradas[entradas.length - saltos].strip();
        return IP.matcher(ip).matches() ? ip : null;
    }

    /**
     * Clave de límite de una IP: IPv4 tal cual, IPv6 agrupada por /64 (un cliente suele tener una
     * /64 entera, y si no se agrupa podría rotar direcciones para esquivar el límite e inflar la memoria).
     */
    static String clave(String ip) {
        if (ip == null || ip.indexOf(':') < 0) {
            return ip;
        }
        try {
            // Con ':' es un literal IPv6 (ya validado por el patrón): no hace DNS.
            byte[] bytes = InetAddress.getByName(ip).getAddress();
            if (bytes.length != 16) {
                return ip;   // IPv4 mapeada: Java ya la devuelve como IPv4
            }
            return HexFormat.of().formatHex(bytes, 0, 8) + "::/64";
        } catch (UnknownHostException e) {
            return ip;
        }
    }
}
