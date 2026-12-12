package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.DatosRiot.campo;
import static com.genlol.api.ingesta.DatosRiot.entero;

import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;

/**
 * Página de runas completa de un Participante (KAN-69). El estilo secundario no está acá: ya es un
 * dato de {@link Equipamiento}. Una lista con algún valor inválido queda null entera: a medias se
 * leería como otra página.
 *
 * @param principales del árbol principal; la primera es la runa clave
 * @param fragmentos  ofensivo, flexible y defensivo, en ese orden
 */
record Runas(Integer estiloPrincipal, List<Integer> principales, List<Integer> secundarias, List<Integer> fragmentos) {

    static final Runas VACIAS = new Runas(null, null, null, null);

    static Runas de(JsonNode principal, JsonNode secundario, JsonNode fragmentos) {
        return new Runas(
                entero(campo(principal, "style"), 1, Equipamiento.ID_MAXIMO),
                selecciones(principal),
                selecciones(secundario),
                ids(campo(fragmentos, "offense"), campo(fragmentos, "flex"), campo(fragmentos, "defense")));
    }

    boolean vacias() {
        return equals(VACIAS);
    }

    private static List<Integer> selecciones(JsonNode estilo) {
        JsonNode lista = campo(estilo, "selections");
        if (lista == null || !lista.isArray() || lista.isEmpty() || lista.size() > Equipamiento.SELECCIONES_MAXIMAS) {
            return null;
        }
        JsonNode[] perks = new JsonNode[lista.size()];
        for (int i = 0; i < perks.length; i++) {
            perks[i] = campo(lista.get(i), "perk");
        }
        return ids(perks);
    }

    private static List<Integer> ids(JsonNode... valores) {
        List<Integer> ids = new ArrayList<>(valores.length);
        for (JsonNode valor : valores) {
            Integer id = entero(valor, 1, Equipamiento.ID_MAXIMO);
            if (id == null) {
                return null;
            }
            ids.add(id);
        }
        return List.copyOf(ids);
    }
}
