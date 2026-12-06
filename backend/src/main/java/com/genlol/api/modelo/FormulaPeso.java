package com.genlol.api.modelo;

import java.io.Serializable;
import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** Peso de una Métrica para un Rol en una versión de la Fórmula. */
@Entity
@Table(name = "formula_peso")
public class FormulaPeso {

    @Embeddable
    public record Id(
            @Column(name = "formula_version_id") Short formulaVersionId,
            @Enumerated(EnumType.STRING) @Column(length = 8) Rol rol,
            @Column(name = "metrica_codigo", length = 32) String metricaCodigo) implements Serializable {
    }

    @EmbeddedId
    private Id id;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal peso;

    protected FormulaPeso() {
    }

    public Id getId() {
        return id;
    }

    public BigDecimal getPeso() {
        return peso;
    }
}
