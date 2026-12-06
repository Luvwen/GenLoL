package com.genlol.api.evaluacion;

import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Una versión de la Fórmula: peso (en %) de cada Métrica por Rol. Cada Rol suma 100.
 * Un Participante sin Rol usa el promedio de los pesos de todos los Roles.
 */
public record Formula(short versionId, String codigo, Map<String, Map<Metrica, Double>> pesosPorRol) {

    public Formula {
        pesosPorRol = Map.copyOf(pesosPorRol);
        if (pesosPorRol.isEmpty()) {
            throw new IllegalArgumentException("La Fórmula no tiene pesos");
        }
    }

    Map<Metrica, Double> pesos(String rol) {
        Map<Metrica, Double> delRol = rol == null ? null : pesosPorRol.get(rol);
        if (delRol != null) {
            return delRol;
        }
        // Roles en orden fijo y división al final: el resultado no depende del orden del mapa.
        Map<Metrica, Double> suma = new EnumMap<>(Metrica.class);
        new TreeMap<>(pesosPorRol).values().forEach(pesos -> pesos.forEach((m, p) -> suma.merge(m, p, Double::sum)));
        Map<Metrica, Double> promedio = new EnumMap<>(Metrica.class);
        suma.forEach((m, total) -> promedio.put(m, total / pesosPorRol.size()));
        return promedio;
    }
}
