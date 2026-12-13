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

    /** Curva de la Nota (KAN-67): LINEAL o SUAVE. */
    @Column(nullable = false, length = 16)
    private String curva;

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

    public String getCurva() {
        return curva;
    }

    public Instant getCreadaEn() {
        return creadaEn;
    }
}
