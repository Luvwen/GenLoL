package com.genlol.api.ingesta;

import tools.jackson.databind.JsonNode;

/** Lectura defensiva de valores de Match-v5: un tipo raro o fuera de rango queda null. */
final class DatosRiot {

    private DatosRiot() {
    }

    /** Entero JSON entre {@code minimo} y {@code maximo}; si no, null (strings y decimales también). */
    static Integer entero(JsonNode valor, int minimo, int maximo) {
        if (valor == null || !valor.isIntegralNumber() || !valor.canConvertToInt()) {
            return null;
        }
        int n = valor.intValue();
        return n >= minimo && n <= maximo ? n : null;
    }

    /** Elemento {@code i} de una lista JSON, o null si no es lista o no llega. */
    static JsonNode elemento(JsonNode lista, int i) {
        return lista != null && lista.isArray() && i < lista.size() ? lista.get(i) : null;
    }

    /** Campo de un objeto JSON, o null si no es objeto. */
    static JsonNode campo(JsonNode objeto, String nombre) {
        return objeto != null && objeto.isObject() ? objeto.get(nombre) : null;
    }
}
