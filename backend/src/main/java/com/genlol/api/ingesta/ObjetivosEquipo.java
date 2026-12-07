package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.DatosRiot.campo;
import static com.genlol.api.ingesta.DatosRiot.elemento;
import static com.genlol.api.ingesta.DatosRiot.entero;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;

/**
 * Objetivos de un equipo en la Partida, de {@code info.teams} (KAN-45). El resultado y las kills del
 * equipo no se guardan acá: se derivan de sus Participantes (ya guardados), para no duplicarlos.
 * Cada conteo es opcional: si falta o no cierra queda null.
 */
record ObjetivosEquipo(
        short equipo,
        Integer torres,
        Integer inhibidores,
        Integer dragones,
        Integer heraldos,
        Integer barones) {

    /** Arena tiene hasta 8 equipos: más que esto es una respuesta rara y se ignora entera. */
    static final int EQUIPOS_MAXIMOS = 16;
    /** Tope de un conteo de objetivos (coincide con los CHECK de equipo_partida). */
    static final int CONTEO_MAXIMO = 1_000;

    /** Equipos válidos y sin repetir; un equipo sin id válido se omite. Lista vacía si no hay datos. */
    static List<ObjetivosEquipo> de(JsonNode equipos) {
        if (equipos == null || !equipos.isArray() || equipos.size() > EQUIPOS_MAXIMOS) {
            return List.of();
        }
        List<ObjetivosEquipo> lista = new ArrayList<>();
        Set<Integer> vistos = new HashSet<>();
        for (int i = 0; i < equipos.size(); i++) {
            JsonNode e = elemento(equipos, i);
            Integer id = entero(campo(e, "teamId"), 1, Short.MAX_VALUE);
            if (id == null || !vistos.add(id)) {
                continue;
            }
            JsonNode objetivos = campo(e, "objectives");
            lista.add(new ObjetivosEquipo(id.shortValue(),
                    kills(objetivos, "tower"), kills(objetivos, "inhibitor"), kills(objetivos, "dragon"),
                    kills(objetivos, "riftHerald"), kills(objetivos, "baron")));
        }
        return List.copyOf(lista);
    }

    private static Integer kills(JsonNode objetivos, String nombre) {
        return entero(campo(campo(objetivos, nombre), "kills"), 0, CONTEO_MAXIMO);
    }
}
