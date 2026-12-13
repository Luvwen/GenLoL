package com.genlol.api.ingesta;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;
import java.util.function.LongSupplier;

import com.genlol.api.riot.Dormidor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Recorrido común de los backfills de Partidas (KAN-60, KAN-69): tandas por id, tope, pausa entre
 * Partidas, conteos y corte si Riot no está disponible. Qué falta y cómo se completa cada Partida lo
 * pone cada backfill.
 *
 * @param nombre    para los logs, que llevan solo contadores
 * @param contar    Partidas pendientes
 * @param tandas    siguiente tanda en orden de id
 * @param completar una Partida; nunca lanza por un fallo de Riot o de la base
 * @param pausa     entre una Partida y otra, para cuidar la cuota
 * @param fallosParaDetener Partidas seguidas con {@code NO_DISPONIBLE} que cortan el recorrido
 */
record RecorridoBackfill(String nombre, LongSupplier contar, Tandas tandas,
        Function<BackfillItemsRepositorio.Pendiente, Desenlace> completar, Duration pausa, int lote,
        int fallosParaDetener, Dormidor dormidor) {

    private static final Logger log = LoggerFactory.getLogger(RecorridoBackfill.class);

    enum Desenlace {
        COMPLETADA, OMITIDA, ERROR,
        /** Error porque Riot no respondió: varios seguidos detienen el recorrido. */
        NO_DISPONIBLE, DETENER
    }

    @FunctionalInterface
    interface Tandas {
        List<BackfillItemsRepositorio.Pendiente> despuesDe(long id, int limite);
    }

    BackfillItemsService.Resultado recorrer(BackfillItemsService.Opciones opciones) {
        long pendientes = contar.getAsLong();
        int tope = opciones.maximo() == null ? Integer.MAX_VALUE : opciones.maximo();
        log.info("{}: {} Partidas pendientes{}", nombre, pendientes,
                opciones.simulacion() ? " (simulación: no se escribe ni se llama a Riot)" : "");
        if (opciones.simulacion() || pendientes == 0) {
            return new BackfillItemsService.Resultado(pendientes, 0, 0, 0, pendientes, false);
        }

        int completadas = 0;
        int omitidas = 0;
        int errores = 0;
        int procesadas = 0;
        int fallosSeguidos = 0;
        boolean detenido = false;
        long ultima = 0;
        tandas:
        while (procesadas < tope) {
            List<BackfillItemsRepositorio.Pendiente> tanda = tandas.despuesDe(ultima, Math.min(lote, tope - procesadas));
            if (tanda.isEmpty()) {
                break;
            }
            for (BackfillItemsRepositorio.Pendiente p : tanda) {
                ultima = p.id();
                procesadas++;
                if (procesadas > 1) {
                    dormidor.dormir(pausa);
                }
                Desenlace desenlace = completar.apply(p);
                fallosSeguidos = desenlace == Desenlace.NO_DISPONIBLE ? fallosSeguidos + 1 : 0;
                switch (desenlace) {
                    case COMPLETADA -> completadas++;
                    case OMITIDA -> omitidas++;
                    case ERROR -> errores++;
                    case NO_DISPONIBLE -> {
                        errores++;
                        if (fallosSeguidos >= fallosParaDetener) {
                            detenido = true;
                            break tandas;
                        }
                    }
                    case DETENER -> {
                        errores++;
                        detenido = true;
                        break tandas;
                    }
                }
            }
            log.info("{}: {} procesadas ({} completadas, {} omitidas, {} con error)", nombre, procesadas, completadas,
                    omitidas, errores);
        }
        long restantes = contar.getAsLong();
        log.info("{} terminado: {} completadas, {} omitidas, {} con error, {} restantes{}", nombre, completadas,
                omitidas, errores, restantes, detenido ? " (detenido: Riot no disponible)" : "");
        return new BackfillItemsService.Resultado(pendientes, completadas, omitidas, errores, restantes, detenido);
    }
}
