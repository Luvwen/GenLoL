package com.genlol.api.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Metrica {

    @Id
    @Column(length = 32)
    private String codigo;

    @Column(nullable = false, length = 64)
    private String nombre;

    protected Metrica() {
    }

    public String getCodigo() {
        return codigo;
    }

    public String getNombre() {
        return nombre;
    }
}
