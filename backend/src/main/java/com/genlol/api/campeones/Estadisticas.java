package com.genlol.api.campeones;

import java.math.BigDecimal;
import java.util.List;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;

/**
 * Contrato JSON de {@code GET /campeones/{id}/estadisticas}. Solo agregados: sin PUUID, Riot ID ni ids de
 * Perfil o de Partida.
 *
 * @param rol       Rol aplicado: el pedido o el más jugado; nulo si no hay Partidas
 * @param tier      tier pedido; nulo = todos
 * @param region    región pedida, en minúscula; nulo = todas
 * @param winrate   porcentaje de victorias (0 a 100, un decimal); nulo sin Partidas
 * @param partidasMuestra cuántas de las {@code partidas} del Rol aplicado vienen de la Muestra Apex (KAN-111)
 * @param posiciones siempre los 5 Roles, en orden TOP, JUNGLE, MIDDLE, BOTTOM, UTILITY
 */
record Estadisticas(int campeonId, Rol rol, Tier tier, String region, int partidas, int victorias,
        BigDecimal winrate, int partidasMuestra, List<Posicion> posiciones) {

    record Posicion(Rol rol, int partidas) {
    }
}
