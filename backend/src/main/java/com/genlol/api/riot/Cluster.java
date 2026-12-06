package com.genlol.api.riot;

/** Enrutamiento regional de Riot: el host que atiende Account-v1 y Match-v5. */
public enum Cluster {
    AMERICAS, ASIA, EUROPE, SEA;

    public String host() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
