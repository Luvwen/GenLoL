package com.genlol.api.benchmark;

/** Tiers de Riot de menor a mayor; el nombre coincide con {@code tier.codigo}. Lista blanca de la consulta. */
public enum Tier {
    IRON, BRONZE, SILVER, GOLD, PLATINUM, EMERALD, DIAMOND, MASTER, GRANDMASTER, CHALLENGER;

    /** @return el tier de un código de la base, o vacío si no se conoce */
    static java.util.Optional<Tier> deCodigo(String codigo) {
        for (Tier t : values()) {
            if (t.name().equals(codigo)) {
                return java.util.Optional.of(t);
            }
        }
        return java.util.Optional.empty();
    }
}
