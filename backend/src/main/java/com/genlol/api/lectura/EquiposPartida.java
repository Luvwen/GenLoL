package com.genlol.api.lectura;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Arma los equipos del detalle (KAN-47): resultado y kills de sus Participantes, objetivos guardados. */
final class EquiposPartida {

    /** Objetivos guardados de un equipo (equipo_partida); cada uno puede ser nulo. */
    record Objetivos(Integer torres, Integer inhibidores, Integer dragones, Integer heraldos, Integer barones) {
        static final Objetivos NINGUNO = new Objetivos(null, null, null, null, null);
    }

    private EquiposPartida() {
    }

    /** Un equipo por cada número de equipo de los Participantes, en orden; sin objetivos, nulos. */
    static List<Respuestas.Equipo> armar(List<Respuestas.Participante> participantes, Map<Integer, Objetivos> objetivos) {
        Map<Integer, int[]> totales = new TreeMap<>();          // equipo -> {ganó (0/1), kills, oro}
        for (Respuestas.Participante p : participantes) {
            int[] t = totales.computeIfAbsent(p.equipo(), k -> new int[3]);
            t[0] |= p.gano() ? 1 : 0;
            t[1] += p.asesinatos();
            t[2] += p.oro();
        }
        return totales.entrySet().stream().map(e -> {
            Objetivos o = objetivos.getOrDefault(e.getKey(), Objetivos.NINGUNO);
            return new Respuestas.Equipo(e.getKey(), e.getValue()[0] == 1, e.getValue()[1], e.getValue()[2], o.torres(), o.inhibidores(),
                    o.dragones(), o.heraldos(), o.barones());
        }).toList();
    }
}
