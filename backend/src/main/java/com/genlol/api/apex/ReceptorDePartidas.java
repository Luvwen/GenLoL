package com.genlol.api.apex;

import java.util.List;

import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;

/**
 * Qué hacer con los detalles de Partida que el ciclo del Resumen Apex ya descargó (KAN-111). Lo implementa
 * quien los aprovecha; {@code apex} no depende de él.
 */
public interface ReceptorDePartidas {

    /** @param id el id pedido a Riot */
    record Descargada(String id, PartidaRiot partida) {
    }

    /**
     * Se llama en el hilo del ciclo, después de registrar su resultado (Resumen guardado, falla o corte).
     *
     * @param completo false si no se bajaron todos los detalles (corte por sin cupo o 429, o falla del jugador
     *                 por 404, 5xx o respuesta inválida): no conviene pedirle nada más a Riot
     */
    void recibir(Plataforma region, List<Descargada> partidas, boolean completo);
}
