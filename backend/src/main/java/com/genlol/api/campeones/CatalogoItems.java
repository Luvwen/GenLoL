package com.genlol.api.campeones;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;

/**
 * Qué ítems son completos según el {@code item.json} de Data Dragon (KAN-108). Puro.
 * <p>
 * Un ítem es completo si está en el mapa 11 (Grieta del Invocador), tiene componentes ({@code from}), no es
 * consumible ni baratija (tags {@code Consumable} y {@code Trinket}), no es una mejora del ítem inicial de apoyo (tag
 * {@code GoldPer} en él y en alguno de sus componentes; solo en él no alcanza: Descarga Tormentosa lo lleva) y además
 * no se convierte en nada que se pueda comprar ({@code into} vacío o solo de ítems no comprables, que son
 * transformaciones) o es una bota mejorada (tag {@code Boots}). Nunca es completo si alguno de los ítems de los que
 * viene, directa o indirectamente, ya lo es: las botas de nivel 3 son la mejora de una bota ya contada. Los no
 * comprables hoy pueden ser completos: hay Partidas de parches viejos.
 *
 * @param recetas la de cada completo (KAN-118); sin entrada si es anómala
 */
record CatalogoItems(Set<Integer> completos, Map<Integer, Receta> recetas) {

    /** Lo que se acepta como mucho; con más, la respuesta no se considera un catálogo. */
    static final int MAXIMO_ITEMS = 5_000;

    /** Componentes o mejoras de un ítem como mucho; con más, el ítem no es completo. */
    static final int MAXIMO_RELACIONADOS = 200;

    private static final Pattern ID = Pattern.compile("\\d{1,6}");
    private static final Set<String> EXCLUIDOS = Set.of("Consumable", "Trinket");
    private static final String APOYO = "GoldPer";
    private static final String BOTAS = "Boots";

    /** Lo que se lee de cada ítem. {@code from}, {@code into} y {@code tags} nulos = con otro tipo del esperado. */
    private record Item(boolean enLaGrieta, boolean comprable, List<Integer> from, List<Integer> into,
            Set<String> tags) {
    }

    boolean completo(int item) {
        return completos.contains(item);
    }

    /** @throws IllegalArgumentException si no tiene la forma de un catálogo o trae demasiados ítems */
    static CatalogoItems desde(JsonNode raiz) {
        JsonNode datos = raiz == null ? null : raiz.get("data");
        if (datos == null || !datos.isObject() || datos.size() > MAXIMO_ITEMS) {
            throw new IllegalArgumentException("No es un catálogo de ítems");
        }
        Map<Integer, Item> items = new HashMap<>();
        for (var entrada : datos.properties()) {
            if (ID.matcher(entrada.getKey()).matches() && entrada.getValue().isObject()) {
                items.put(Integer.valueOf(entrada.getKey()), item(entrada.getValue()));
            }
        }
        Set<Integer> candidatos = new HashSet<>();
        Map<Integer, List<Integer>> usadoEn = new HashMap<>();
        items.forEach((id, item) -> {
            if (cumple(item, items)) {
                candidatos.add(id);
            }
            if (item.from() != null) {
                item.from().forEach(c -> usadoEn.computeIfAbsent(c, k -> new ArrayList<>()).add(id));
            }
        });
        // Se descartan los que vienen, directa o indirectamente, de otro candidato.
        Set<Integer> mejoras = new HashSet<>();
        var pendientes = new ArrayDeque<Integer>(candidatos);
        while (!pendientes.isEmpty()) {
            for (Integer mejora : usadoEn.getOrDefault(pendientes.pop(), List.of())) {
                if (mejoras.add(mejora)) {
                    pendientes.push(mejora);
                }
            }
        }
        candidatos.removeAll(mejoras);
        Map<Integer, List<Integer>> from = new HashMap<>();
        items.forEach((id, item) -> from.put(id, item.from()));
        Map<Integer, Receta> recetas = new HashMap<>();
        for (Integer completo : candidatos) {
            Receta receta = Receta.de(completo, from);
            if (receta != null) {
                recetas.put(completo, receta);
            }
        }
        return new CatalogoItems(Set.copyOf(candidatos), Map.copyOf(recetas));
    }

    /** Las condiciones propias del ítem, sin mirar de qué viene. */
    private static boolean cumple(Item item, Map<Integer, Item> items) {
        if (!item.enLaGrieta() || item.from() == null || item.from().isEmpty() || item.into() == null
                || item.tags() == null || item.tags().stream().anyMatch(EXCLUIDOS::contains)) {
            return false;
        }
        if (deApoyo(item) && item.from().stream().map(items::get).anyMatch(CatalogoItems::deApoyo)) {
            return false;
        }
        return item.tags().contains(BOTAS)
                || item.into().stream().map(items::get).noneMatch(mejora -> mejora != null && mejora.comprable());
    }

    private static boolean deApoyo(Item item) {
        return item != null && item.tags() != null && item.tags().contains(APOYO);
    }

    private static Item item(JsonNode nodo) {
        JsonNode mapa = nodo.path("maps").path("11");
        JsonNode comprable = nodo.path("gold").path("purchasable");
        return new Item(mapa.isBoolean() && mapa.booleanValue(),
                !(comprable.isBoolean() && !comprable.booleanValue()),
                ids(nodo.get("from")), ids(nodo.get("into")), tags(nodo.get("tags")));
    }

    /** Vacía sin el campo; nula si no es una lista de ids o es demasiado larga. */
    private static List<Integer> ids(JsonNode nodo) {
        if (nodo == null) {
            return List.of();
        }
        if (!nodo.isArray() || nodo.size() > MAXIMO_RELACIONADOS) {
            return null;
        }
        List<Integer> ids = new ArrayList<>(nodo.size());
        for (JsonNode valor : nodo) {
            if (!valor.isString() || !ID.matcher(valor.asString()).matches()) {
                return null;
            }
            ids.add(Integer.valueOf(valor.asString()));
        }
        return ids;
    }

    /** Nula sin una lista de textos: sin tags no se puede descartar que sea un consumible. */
    private static Set<String> tags(JsonNode nodo) {
        if (nodo == null || !nodo.isArray()) {
            return null;
        }
        Set<String> tags = new HashSet<>();
        for (JsonNode valor : nodo) {
            if (!valor.isString()) {
                return null;
            }
            tags.add(valor.asString());
        }
        return tags;
    }
}
