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
public class Partida {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "riot_id", nullable = false, unique = true, length = 32)
    private String riotId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "region_codigo")
    private Region region;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cola_id")
    private Cola cola;

    @Column(nullable = false)
    private Instant inicio;

    @Column(name = "duracion_segundos", nullable = false)
    private int duracionSegundos;

    @Column(name = "version_juego", nullable = false, length = 32)
    private String versionJuego;

    @Column(name = "es_remake", nullable = false)
    private boolean esRemake;

    @Column(name = "creado_en", nullable = false, insertable = false, updatable = false)
    private Instant creadoEn;

    protected Partida() {
    }

    public Long getId() {
        return id;
    }

    public String getRiotId() {
        return riotId;
    }

    public Region getRegion() {
        return region;
    }

    public Cola getCola() {
        return cola;
    }

    public Instant getInicio() {
        return inicio;
    }

    public int getDuracionSegundos() {
        return duracionSegundos;
    }

    public String getVersionJuego() {
        return versionJuego;
    }

    public boolean isEsRemake() {
        return esRemake;
    }

    public Instant getCreadoEn() {
        return creadoEn;
    }
}
