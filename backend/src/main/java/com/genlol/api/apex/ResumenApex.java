package com.genlol.api.apex;

import java.util.List;

/**
 * Resultado del cálculo del Resumen Apex (KAN-101, ADR 0006): hasta 2 roles y 3 campeones, del más al menos
 * jugado, y cuántas partidas válidas se analizaron. Con menos del mínimo las dos listas quedan vacías.
 */
public record ResumenApex(List<String> roles, List<Integer> campeones, int partidasAnalizadas) {

    public ResumenApex {
        roles = List.copyOf(roles);
        campeones = List.copyOf(campeones);
    }
}
