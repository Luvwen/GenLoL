package com.genlol.api.modelo;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;

/** Nota (si corresponde) y Puesto de un Participante para una versión de la Fórmula. */
@Entity
public class Evaluacion {

    @Embeddable
    public record Id(
            @Column(name = "participante_id") Long participanteId,
            @Column(name = "formula_version_id") Short formulaVersionId) implements Serializable {
    }

    @EmbeddedId
    private Id id;

    /** Nula para un Abandono: tiene Puesto pero no Nota. */
    @Column(precision = 4, scale = 2)
    private BigDecimal nota;

    @Column(nullable = false)
    private short puesto;

    @Column(name = "calculada_en", nullable = false, insertable = false, updatable = false)
    private Instant calculadaEn;

    protected Evaluacion() {
    }

    public Id getId() {
        return id;
    }

    public BigDecimal getNota() {
        return nota;
    }

    public short getPuesto() {
        return puesto;
    }

    public Instant getCalculadaEn() {
        return calculadaEn;
    }
}
