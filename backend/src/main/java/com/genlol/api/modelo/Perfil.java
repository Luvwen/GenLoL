package com.genlol.api.modelo;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
public class Perfil {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 78)
    private String puuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "region_codigo")
    private Region region;

    @Column(name = "nombre_juego", nullable = false, length = 32)
    private String nombreJuego;

    @Column(nullable = false, length = 8)
    private String etiqueta;

    @Column(name = "ultima_actualizacion")
    private Instant ultimaActualizacion;

    @Column(name = "creado_en", nullable = false, insertable = false, updatable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false, insertable = false, updatable = false)
    private Instant actualizadoEn;

    protected Perfil() {
    }

    public Perfil(String puuid, Region region, String nombreJuego, String etiqueta) {
        this.puuid = puuid;
        this.region = region;
        this.nombreJuego = nombreJuego;
        this.etiqueta = etiqueta;
    }

    public Long getId() {
        return id;
    }

    public String getPuuid() {
        return puuid;
    }

    public Region getRegion() {
        return region;
    }

    public String getNombreJuego() {
        return nombreJuego;
    }

    public String getEtiqueta() {
        return etiqueta;
    }

    public Instant getUltimaActualizacion() {
        return ultimaActualizacion;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }

    public Instant getActualizadoEn() {
        return actualizadoEn;
    }
}
