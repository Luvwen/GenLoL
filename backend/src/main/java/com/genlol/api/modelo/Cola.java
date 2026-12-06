package com.genlol.api.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Cola {

    @Id
    private Integer id;

    @Column(nullable = false, length = 64)
    private String nombre;

    @Column(nullable = false)
    private boolean evaluable;

    private Short jugadores;

    protected Cola() {
    }

    public Integer getId() {
        return id;
    }

    public String getNombre() {
        return nombre;
    }

    public boolean isEvaluable() {
        return evaluable;
    }

    public Short getJugadores() {
        return jugadores;
    }
}
