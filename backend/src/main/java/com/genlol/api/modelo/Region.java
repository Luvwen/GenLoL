package com.genlol.api.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class Region {

    @Id
    @Column(length = 8)
    private String codigo;

    @Column(nullable = false, length = 16)
    private String ruteo;

    @Column(nullable = false, length = 64)
    private String nombre;

    protected Region() {
    }

    public String getCodigo() {
        return codigo;
    }

    public String getRuteo() {
        return ruteo;
    }

    public String getNombre() {
        return nombre;
    }
}
