package com.genlol.api.evaluacion;

import java.util.EnumMap;
import java.util.Map;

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
        Map<Metrica, Double> promedio = new EnumMap<>(Metrica.class);
        for (Map<Metrica, Double> pesos : pesosPorRol.values()) {
            pesos.forEach((m, p) -> promedio.merge(m, p / pesosPorRol.size(), Double::sum));
        }
        return promedio;
    }
}
