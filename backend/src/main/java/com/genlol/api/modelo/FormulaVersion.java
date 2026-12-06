package com.genlol.api.modelo;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "formula_version")
public class FormulaVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Short id;

    @Column(nullable = false, unique = true, length = 16)
    private String codigo;

    @Column(nullable = false)
    private boolean vigente;

    @Column(name = "creada_en", nullable = false, insertable = false, updatable = false)
    private Instant creadaEn;

    protected FormulaVersion() {
    }

    public Short getId() {
        return id;
    }

    public String getCodigo() {
        return codigo;
    }

    public boolean isVigente() {
        return vigente;
    }

    public Instant getCreadaEn() {
        return creadaEn;
    }
}
