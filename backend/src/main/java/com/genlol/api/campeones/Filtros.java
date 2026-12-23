package com.genlol.api.campeones;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.web.ParametroInvalidoException;

/**
 * Filtros ya validados y normalizados de las estadísticas de un campeón; también son la clave de la caché.
 * {@code rol}, {@code tier} y {@code region} nulos = todos (en {@code rol}, la posición más jugada).
 */
record Filtros(int campeonId, Rol rol, Tier tier, Plataforma region) {

    private static final Pattern ID = Pattern.compile("[1-9][0-9]{0,5}");

    /**
     * Valida los valores tal como llegan en la URL, sin distinguir mayúsculas. Un valor ausente o vacío es
     * "todos". Los mensajes son fijos: nunca repiten lo recibido.
     */
    static Filtros de(String campeonId, String rol, String tier, String region) {
        if (campeonId == null || !ID.matcher(campeonId).matches()) {
            throw new ParametroInvalidoException("Campeón inválido: use un id entre 1 y 999999");
        }
        return new Filtros(Integer.parseInt(campeonId),
                deLista(Rol.values(), rol, "Rol inválido: use TOP, JUNGLE, MIDDLE, BOTTOM o UTILITY"),
                deLista(Tier.values(), tier, "Tier inválido: use un tier de IRON a CHALLENGER"),
                region(region));
    }

    private static <E extends Enum<E>> E deLista(E[] lista, String valor, String mensaje) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String normalizado = valor.toUpperCase(Locale.ROOT);
        return Arrays.stream(lista).filter(e -> e.name().equals(normalizado)).findFirst()
                .orElseThrow(() -> new ParametroInvalidoException(mensaje));
    }

    private static Plataforma region(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        return Plataforma.desdeCodigo(valor).orElseThrow(() -> new ParametroInvalidoException("Región inválida"));
    }
}
