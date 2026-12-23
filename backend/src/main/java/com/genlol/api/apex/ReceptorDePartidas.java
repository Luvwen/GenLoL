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
     * Se llama después de guardar el Resumen, en el hilo del ciclo.
     *
     * @param completo false si el ciclo se cortó a mitad de los detalles (sin cupo o 429): no conviene
     *                 pedirle nada más a Riot
     */
    void recibir(Plataforma region, List<Descargada> partidas, boolean completo);
}
