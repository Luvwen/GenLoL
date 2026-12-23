package com.genlol.api.campeones;

import java.math.BigDecimal;
import java.util.List;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

/**
 * Contrato JSON de {@code GET /campeones/{id}/estadisticas}. Solo agregados: sin PUUID, Riot ID ni ids de
 * Perfil o de Partida.
 *
 * @param rol       Rol aplicado: el pedido o el más jugado; nulo si no hay Partidas
 * @param tier      tier pedido; nulo = todos
 * @param region    región pedida, en minúscula; nulo = todas
 * @param winrate   porcentaje de victorias (0 a 100, un decimal); nulo sin Partidas
 * @param partidasMuestra cuántas de las {@code partidas} del Rol aplicado vienen de la Muestra Apex (KAN-111)
 * @param presencia pick rate y ban rate (KAN-114); sus campos van al mismo nivel que los demás
 * @param categoria cómo queda frente a los demás campeones del Rol aplicado (KAN-115)
 * @param posiciones siempre los 5 Roles, en orden TOP, JUNGLE, MIDDLE, BOTTOM, UTILITY
 * @param runas       página de runas más jugada en el Rol aplicado (KAN-107)
 * @param hechizos    par de hechizos más jugado en el Rol aplicado
 * @param habilidades prioridad de habilidades más jugada en el Rol aplicado
 * @param items       ítems iniciales, cores y opciones más jugados en el Rol aplicado (KAN-108)
 */
record Estadisticas(int campeonId, Rol rol, Tier tier, String region, int partidas, int victorias,
        BigDecimal winrate, int partidasMuestra, @JsonUnwrapped Presencia presencia, Categoria categoria,
        List<Posicion> posiciones, Runas runas, Hechizos hechizos, Habilidades habilidades, Items items) {

    Estadisticas con(Presencia otra, Categoria suya) {
        return new Estadisticas(campeonId, rol, tier, region, partidas, victorias, winrate, partidasMuestra, otra,
                suya, posiciones, runas, hechizos, habilidades, items);
    }

    record Posicion(Rol rol, int partidas) {
    }

    /*
     * En los tres primeros bloques y en los iniciales, partidas, victorias y winrate son los de la opción
     * mostrada y partidasConDato, las Partidas con el dato completo de ese bloque. Sin ninguna: ceros, y winrate y
     * contenido nulos.
     */

    /** @param secundarias de menor a mayor; las demás listas van en su orden */
    record Runas(int partidas, int victorias, BigDecimal winrate, int partidasConDato, Integer estiloPrincipal,
            List<Integer> principales, Integer estiloSecundario, List<Integer> secundarias, List<Integer> fragmentos) {
    }

    /** @param hechizo1 el de id menor de los dos */
    record Hechizos(int partidas, int victorias, BigDecimal winrate, int partidasConDato, Integer hechizo1,
            Integer hechizo2) {
    }

    /**
     * @param prioridad Q, W y E (1, 2, 3) de la primera a la última en llegar al máximo
     * @param niveles   18 posiciones, una por nivel (1 = Q ... 4 = R); nula donde ninguna Partida llegó
     */
    record Habilidades(int partidas, int victorias, BigDecimal winrate, int partidasConDato, List<Integer> prioridad,
            List<Integer> niveles) {
    }

    /**
     * @param completosDisponibles false sin el catálogo de ítems: {@code cores} y {@code opciones} van nulos
     * @param opciones             las posiciones 4, 5 y 6, en ese orden
     */
    record Items(ConjuntoItems iniciales, boolean completosDisponibles, Cores cores,
            List<OpcionesDePosicion> opciones, List<Camino> caminos) {
    }

    /**
     * El orden más jugado en que se compran los componentes de un ítem de los cores (KAN-118).
     *
     * @param partidas        Partidas con ese orden
     * @param partidasConDato Partidas que completaron el ítem, con o sin core
     * @param componentes     en orden de compra, con repetidos; vacía = se compra de una vez
     */
    record Camino(int item, int partidas, int partidasConDato, List<Integer> componentes) {
    }

    /** @param items de menor a mayor id */
    record ConjuntoItems(int partidas, int victorias, BigDecimal winrate, int partidasConDato, List<Integer> items) {
    }

    /**
     * @param partidasConDato Partidas que llegaron a 3 ítems completos
     * @param opciones        de 0 a 3, del más jugado al menos (KAN-117)
     */
    record Cores(int partidasConDato, List<OpcionCore> opciones) {
    }

    /** @param items los 3, en orden de compra */
    record OpcionCore(List<Integer> items, int partidas, int victorias, BigDecimal winrate) {
    }

    /**
     * @param partidasConDato Partidas que llegaron a esa posición
     * @param items           de 0 a 3, del más jugado al menos
     */
    record OpcionesDePosicion(int posicion, int partidasConDato, List<OpcionItem> items) {
    }

    record OpcionItem(int item, int partidas, int victorias, BigDecimal winrate) {
    }
}
