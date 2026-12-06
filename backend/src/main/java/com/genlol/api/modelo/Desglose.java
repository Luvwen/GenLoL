package com.genlol.api.modelo;

import java.io.Serializable;
import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Una Métrica del Desglose de una Evaluación. La diferencia se calcula: valor - referencia. */
@Entity
public class Desglose {

    public enum Clasificacion {
        FORTALEZA, PUNTO_DEBIL
    }

    @Embeddable
    public record Id(
            @Column(name = "participante_id") Long participanteId,
            @Column(name = "formula_version_id") Short formulaVersionId,
            @Column(name = "metrica_codigo", length = 32) String metricaCodigo) implements Serializable {
    }

    @EmbeddedId
    private Id id;

    @Column(nullable = false, precision = 12, scale = 4)
    private BigDecimal valor;

    @Column(nullable = false, precision = 12, scale = 4)
    private BigDecimal referencia;

    @Enumerated(EnumType.STRING)
    @Column(length = 12)
    private Clasificacion clasificacion;

    protected Desglose() {
    }

    public Id getId() {
        return id;
    }

    public BigDecimal getValor() {
        return valor;
    }

    public BigDecimal getReferencia() {
        return referencia;
    }

    public Clasificacion getClasificacion() {
        return clasificacion;
    }
}
