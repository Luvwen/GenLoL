package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.DatosRiot.campo;
import static com.genlol.api.ingesta.DatosRiot.elemento;
import static com.genlol.api.ingesta.DatosRiot.entero;

import java.util.List;
import java.util.TreeSet;

import tools.jackson.databind.JsonNode;

/**
 * Campeones baneados en una Partida, de {@code info.teams[].bans[]} (KAN-114). Es la única validación de los
 * baneos: la usan la importación y la Muestra Apex. No guarda quién baneó ni en qué turno.
 */
final class Baneos {

    /** Los de un equipo: son 5 en Solo/Duo; más que esto es una respuesta rara. */
    static final int POR_EQUIPO_MAXIMO = 10;
    /** Tope de un id de campeón (coincide con los CHECK de {@code baneos}). */
    static final int CAMPEON_MAXIMO = 999_999;
    /**
     * Un jugador que no baneó: Riot manda -1. El 0 tampoco es un campeón y se lee igual: la documentación no fija el
     * valor y tomarlo como error dejaría sin dato a la Partida entera.
     */
    private static final int SIN_BANEO_MINIMO = -1;

    private Baneos() {
    }

    /**
     * Ids de menor a mayor, sin repetir: un campeón baneado por los dos equipos va una vez. <b>Nula = no se sabe</b>
     * (los equipos o sus baneos faltan o alguno no cierra: un dato a medias no sirve de base); <b>vacía = nadie
     * baneó</b>.
     */
    static List<Integer> de(JsonNode equipos) {
        if (equipos == null || !equipos.isArray() || equipos.size() < 2
                || equipos.size() > ObjetivosEquipo.EQUIPOS_MAXIMOS) {
            return null;
        }
        TreeSet<Integer> campeones = new TreeSet<>();
        for (int i = 0; i < equipos.size(); i++) {
            JsonNode baneos = campo(elemento(equipos, i), "bans");
            if (baneos == null || !baneos.isArray() || baneos.size() > POR_EQUIPO_MAXIMO) {
                return null;
            }
            for (int j = 0; j < baneos.size(); j++) {
                Integer campeon = entero(campo(elemento(baneos, j), "championId"), SIN_BANEO_MINIMO,
                        CAMPEON_MAXIMO);
                if (campeon == null) {
                    return null;
                }
                if (campeon > 0) {
                    campeones.add(campeon);
                }
            }
        }
        return List.copyOf(campeones);
    }
}
