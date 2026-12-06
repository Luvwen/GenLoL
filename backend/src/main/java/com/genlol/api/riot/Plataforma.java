package com.genlol.api.riot;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * La región del glosario, con el nombre que le da Riot (plataforma). Lista cerrada: es la única fuente de hosts a los que el
 * cliente se conecta. Los códigos coinciden con la tabla {@code region}.
 */
public enum Plataforma {
    BR1(Cluster.AMERICAS, Cluster.AMERICAS),
    LA1(Cluster.AMERICAS, Cluster.AMERICAS),
    LA2(Cluster.AMERICAS, Cluster.AMERICAS),
    NA1(Cluster.AMERICAS, Cluster.AMERICAS),
    JP1(Cluster.ASIA, Cluster.ASIA),
    KR(Cluster.ASIA, Cluster.ASIA),
    EUN1(Cluster.EUROPE, Cluster.EUROPE),
    EUW1(Cluster.EUROPE, Cluster.EUROPE),
    ME1(Cluster.EUROPE, Cluster.EUROPE),
    RU(Cluster.EUROPE, Cluster.EUROPE),
    TR1(Cluster.EUROPE, Cluster.EUROPE),
    // Account-v1 no tiene cluster SEA: se usa ASIA (cualquier cluster resuelve cualquier cuenta).
    OC1(Cluster.ASIA, Cluster.SEA),
    SG2(Cluster.ASIA, Cluster.SEA),
    TW2(Cluster.ASIA, Cluster.SEA),
    VN2(Cluster.ASIA, Cluster.SEA);

    private final Cluster clusterCuentas;
    private final Cluster clusterPartidas;

    Plataforma(Cluster clusterCuentas, Cluster clusterPartidas) {
        this.clusterCuentas = clusterCuentas;
        this.clusterPartidas = clusterPartidas;
    }

    /** Cluster para Account-v1. */
    public Cluster clusterCuentas() {
        return clusterCuentas;
    }

    /** Cluster para Match-v5. */
    public Cluster clusterPartidas() {
        return clusterPartidas;
    }

    /** Código en minúsculas, como en la tabla {@code region} (la2, euw1...). */
    public String codigo() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Busca la plataforma por código, sin distinguir mayúsculas. Cualquier otro valor se rechaza. */
    public static Optional<Plataforma> desdeCodigo(String codigo) {
        if (codigo == null) {
            return Optional.empty();
        }
        String normalizado = codigo.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(p -> p.name().equals(normalizado)).findFirst();
    }
}
