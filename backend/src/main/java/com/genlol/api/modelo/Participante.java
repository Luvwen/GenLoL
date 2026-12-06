package com.genlol.api.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
public class Participante {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "partida_id")
    private Partida partida;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "perfil_id")
    private Perfil perfil;

    @Column(nullable = false)
    private short equipo;

    @Enumerated(EnumType.STRING)
    @Column(length = 8)
    private Rol rol;

    @Column(name = "campeon_id", nullable = false)
    private int campeonId;

    @Column(nullable = false)
    private boolean gano;

    @Column(nullable = false)
    private boolean abandono;

    @Column(name = "segundo_salida")
    private Integer segundoSalida;

    @Column(nullable = false)
    private short asesinatos;

    @Column(nullable = false)
    private short muertes;

    @Column(nullable = false)
    private short asistencias;

    @Column(nullable = false)
    private int cs;

    @Column(nullable = false)
    private int oro;

    @Column(name = "dano_campeones", nullable = false)
    private int danoCampeones;

    @Column(name = "puntaje_vision", nullable = false)
    private int puntajeVision;

    @Column(name = "dano_objetivos", nullable = false)
    private int danoObjetivos;

    @Column(nullable = false)
    private short torres;

    @Column(nullable = false)
    private short dragones;

    @Column(nullable = false)
    private short barones;

    protected Participante() {
    }

    public Long getId() {
        return id;
    }

    public Partida getPartida() {
        return partida;
    }

    public Perfil getPerfil() {
        return perfil;
    }

    public short getEquipo() {
        return equipo;
    }

    public Rol getRol() {
        return rol;
    }

    public int getCampeonId() {
        return campeonId;
    }

    public boolean isGano() {
        return gano;
    }

    public boolean isAbandono() {
        return abandono;
    }

    public Integer getSegundoSalida() {
        return segundoSalida;
    }

    public short getAsesinatos() {
        return asesinatos;
    }

    public short getMuertes() {
        return muertes;
    }

    public short getAsistencias() {
        return asistencias;
    }

    public int getCs() {
        return cs;
    }

    public int getOro() {
        return oro;
    }

    public int getDanoCampeones() {
        return danoCampeones;
    }

    public int getPuntajeVision() {
        return puntajeVision;
    }

    public int getDanoObjetivos() {
        return danoObjetivos;
    }

    public short getTorres() {
        return torres;
    }

    public short getDragones() {
        return dragones;
    }

    public short getBarones() {
        return barones;
    }
}
