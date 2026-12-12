package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.DatosRiot.campo;
import static com.genlol.api.ingesta.DatosRiot.elemento;
import static com.genlol.api.ingesta.DatosRiot.entero;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import tools.jackson.databind.JsonNode;

import com.genlol.api.riot.PartidaRiot;

/**
 * Ítems, hechizos, runas y nivel de campeón de un Participante (KAN-45). Todo es opcional: un dato
 * que falta o no cierra queda null sin invalidar la Partida.
 *
 * @param items siete slots (0-5 ítems, 6 baratija); null = slot vacío (Riot manda 0) o inválido
 * @param runas página de runas completa (KAN-69)
 */
record Equipamiento(
        List<Integer> items,
        Integer hechizo1,
        Integer hechizo2,
        Integer runaPrincipal,
        Integer estiloSecundario,
        Integer nivelCampeon,
        Runas runas) {

    static final int SLOTS = 7;
    /** Topes: coinciden con los CHECK de participante y participante_item. */
    static final int ID_MAXIMO = 99_999;
    static final int NIVEL_MAXIMO = 30;
    /** Riot manda dos estilos (principal y secundario): más que esto es una respuesta rara. */
    static final int ESTILOS_MAXIMOS = 4;
    static final int SELECCIONES_MAXIMAS = 6;

    static final Equipamiento VACIO = new Equipamiento(Collections.nCopies(SLOTS, null), null, null, null, null, null,
            Runas.VACIAS);

    static Equipamiento de(PartidaRiot.Participante p) {
        List<Integer> items = new ArrayList<>(SLOTS);
        // Arrays.asList admite nulos (Riot puede no mandar un slot); 0 = slot vacío, queda null.
        for (JsonNode item : Arrays.asList(p.item0(), p.item1(), p.item2(), p.item3(), p.item4(), p.item5(), p.item6())) {
            items.add(entero(item, 1, ID_MAXIMO));
        }
        JsonNode estilos = campo(p.perks(), "styles");
        boolean estilosValidos = estilos != null && estilos.isArray() && estilos.size() <= ESTILOS_MAXIMOS;
        JsonNode principal = estilosValidos ? estilo(estilos, "primaryStyle", 0) : null;
        JsonNode secundario = estilosValidos ? estilo(estilos, "subStyle", 1) : null;
        JsonNode selecciones = campo(principal, "selections");
        boolean seleccionesValidas = selecciones != null && selecciones.isArray() && selecciones.size() <= SELECCIONES_MAXIMAS;
        return new Equipamiento(
                Collections.unmodifiableList(items),
                entero(p.summoner1Id(), 1, ID_MAXIMO),
                entero(p.summoner2Id(), 1, ID_MAXIMO),
                seleccionesValidas ? entero(campo(elemento(selecciones, 0), "perk"), 1, ID_MAXIMO) : null,
                entero(campo(secundario, "style"), 1, ID_MAXIMO),
                entero(p.champLevel(), 1, NIVEL_MAXIMO),
                Runas.de(principal, secundario, campo(p.perks(), "statPerks")));
    }

    /** El estilo con esa {@code description}; si ninguno la trae, el de esa posición (orden de Riot). */
    private static JsonNode estilo(JsonNode estilos, String descripcion, int posicion) {
        for (int i = 0; i < estilos.size(); i++) {
            JsonNode d = campo(estilos.get(i), "description");
            if (d != null && d.isString() && descripcion.equals(d.asString())) {
                return estilos.get(i);
            }
        }
        return elemento(estilos, posicion);
    }
}
