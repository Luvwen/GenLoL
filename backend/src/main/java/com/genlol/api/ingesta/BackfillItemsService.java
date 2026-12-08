package com.genlol.api.ingesta;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.genlol.api.riot.Dormidor;
import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

/**
 * Backfill de ítems, runas y hechizos de las Partidas guardadas antes de KAN-45 (KAN-60). Lo lanza
 * solo {@link BackfillItemsComando} (perfil "backfill"): no hay ruta HTTP.
 * <ul>
 * <li>Pide cada Partida a Match-V5 y la traduce con {@link MapeoPartida}, como la ingesta.</li>
 * <li>Una transacción por Partida: un fallo no revierte las ya completas.</li>
 * <li>Reanudable e idempotente: solo toma Partidas sin ítems y sin revisar, y marca cada una al
 * terminarla. Una segunda corrida no cambia datos ni llama a Riot.</li>
 * <li>Cuida la cuota: un pedido cada {@code 60 s / presupuesto}, más el limitador, los reintentos
 * con Retry-After y el circuito del {@link RiotClient}. Si Riot no está disponible (circuito
 * abierto, 429 largo) o rechaza la key, se detiene.</li>
 * <li>Logs solo con contadores e ids internos: nunca PUUID, Riot ID ni URL.</li>
 * </ul>
 */
@Service
public class BackfillItemsService {

    private static final Logger log = LoggerFactory.getLogger(BackfillItemsService.class);

    /** @param maximo tope de Partidas a procesar en esta corrida; null = todas */
    public record Opciones(boolean simulacion, Integer maximo) {
    }

    /**
     * @param pendientes  sin ítems y sin revisar al empezar
     * @param completadas pedidas a Riot y completadas
     * @param omitidas    Riot ya no las tiene (404), mandó datos inválidos o no tiene ítems de nadie:
     *                    quedan marcadas y contadas
     * @param errores     fallaron (base, Riot rechazó el pedido o ningún PUUID coincide): no se marcan y
     *                    se reintentan en otra corrida
     * @param restantes   sin ítems y sin revisar al terminar
     * @param detenido    se cortó porque Riot no está disponible o rechazó la key
     */
    public record Resultado(long pendientes, int completadas, int omitidas, int errores, long restantes,
            boolean detenido) {
    }

    private final BackfillItemsRepositorio repositorio;
    private final RiotClient riot;
    private final TransactionOperations tx;
    private final BackfillItemsProperties props;
    private final Dormidor dormidor;

    @Autowired
    BackfillItemsService(BackfillItemsRepositorio repositorio, RiotClient riot, TransactionOperations tx,
            BackfillItemsProperties props) {
        this(repositorio, riot, tx, props, Dormidor.REAL);
    }

    BackfillItemsService(BackfillItemsRepositorio repositorio, RiotClient riot, TransactionOperations tx,
            BackfillItemsProperties props, Dormidor dormidor) {
        this.repositorio = repositorio;
        this.riot = riot;
        this.tx = tx;
        this.props = props;
        this.dormidor = dormidor;
    }

    /** @return vacío si ya hay otra corrida en curso (bloqueo de Postgres) */
    public Optional<Resultado> correr(Opciones opciones) {
        Optional<BackfillItemsRepositorio.Bloqueo> bloqueo = repositorio.bloquear();
        if (bloqueo.isEmpty()) {
            log.warn("Backfill de ítems: ya hay otra corrida en curso");
            return Optional.empty();
        }
        try (BackfillItemsRepositorio.Bloqueo b = bloqueo.get()) {
            return Optional.of(procesar(opciones));
        }
    }

    private Resultado procesar(Opciones opciones) {
        long pendientes = repositorio.contarPendientes();
        int tope = opciones.maximo() == null ? Integer.MAX_VALUE : opciones.maximo();
        log.info("Backfill de ítems: {} Partidas sin ítems ni revisar{}", pendientes,
                opciones.simulacion() ? " (simulación: no se escribe ni se llama a Riot)" : "");
        if (opciones.simulacion() || pendientes == 0) {
            return new Resultado(pendientes, 0, 0, 0, pendientes, false);
        }

        Duration pausa = Duration.ofMillis(60_000L / props.presupuestoPorMinuto());
        int completadas = 0;
        int omitidas = 0;
        int errores = 0;
        int procesadas = 0;
        boolean detenido = false;
        long ultima = 0;
        tandas:
        while (procesadas < tope) {
            List<BackfillItemsRepositorio.Pendiente> tanda =
                    repositorio.pendientes(ultima, Math.min(props.lote(), tope - procesadas));
            if (tanda.isEmpty()) {
                break;
            }
            for (BackfillItemsRepositorio.Pendiente p : tanda) {
                ultima = p.id();
                procesadas++;
                if (procesadas > 1) {
                    dormidor.dormir(pausa);
                }
                switch (completar(p)) {
                    case COMPLETADA -> completadas++;
                    case OMITIDA -> omitidas++;
                    case ERROR -> errores++;
                    case DETENER -> {
                        errores++;
                        detenido = true;
                        break tandas;
                    }
                }
            }
            log.info("Backfill de ítems: {} procesadas ({} completadas, {} omitidas, {} con error)", procesadas,
                    completadas, omitidas, errores);
        }
        long restantes = repositorio.contarPendientes();
        log.info("Backfill de ítems terminado: {} completadas, {} omitidas, {} con error, {} restantes{}", completadas,
                omitidas, errores, restantes, detenido ? " (detenido: Riot no disponible)" : "");
        return new Resultado(pendientes, completadas, omitidas, errores, restantes, detenido);
    }

    private enum Desenlace {
        COMPLETADA, OMITIDA, ERROR, DETENER
    }

    private Desenlace completar(BackfillItemsRepositorio.Pendiente p) {
        Optional<Plataforma> region = Plataforma.desdeCodigo(p.region());
        if (region.isEmpty()) {
            log.warn("Backfill de ítems: Partida {} con región desconocida, se omite", p.id());
            return marcar(p, Desenlace.OMITIDA);
        }
        Plataforma plataforma = region.get();
        PartidaRiot detalle;
        try {
            detalle = riot.partida(p.riotId(), plataforma);
        } catch (RiotException.NoEncontrado e) {
            log.info("Backfill de ítems: Riot ya no tiene la Partida {}, se omite", p.id());
            return marcar(p, Desenlace.OMITIDA);
        } catch (RiotException.NoDisponible | RiotException.ClaveInvalida e) {
            log.warn("Backfill de ítems: se detiene en la Partida {}: {}", p.id(), e.getClass().getSimpleName());
            return Desenlace.DETENER;
        } catch (RiotException | IllegalArgumentException e) {
            log.warn("Backfill de ítems: Partida {} rechazada por Riot ({}), queda para otra corrida", p.id(),
                    e.getClass().getSimpleName());
            return Desenlace.ERROR;
        }
        Optional<PartidaImportada> partida = MapeoPartida.mapear(p.riotId(), plataforma, detalle);
        if (partida.isEmpty()) {
            log.warn("Backfill de ítems: datos de Riot inválidos para la Partida {}, se omite", p.id());
            return marcar(p, Desenlace.OMITIDA);
        }
        try {
            Integer completados = tx.execute(s -> repositorio.completar(p.id(), partida.get()));
            if (completados == null || completados == 0) {
                // Ningún PUUID de Riot coincide con los guardados: no se marca, queda para revisar.
                log.warn("Backfill de ítems: ningún Participante de la Partida {} coincide con Riot, queda pendiente",
                        p.id());
                return Desenlace.ERROR;
            }
            if (sinItems(partida.get())) {
                // Riot no tiene ítems de nadie (p. ej. un Remake): queda marcada y contada como omitida.
                log.info("Backfill de ítems: Riot no tiene ítems de la Partida {}, se omite", p.id());
                return Desenlace.OMITIDA;
            }
            return Desenlace.COMPLETADA;
        } catch (RuntimeException e) {
            log.warn("Backfill de ítems: no se pudo guardar la Partida {}: {}", p.id(), e.getClass().getSimpleName());
            return Desenlace.ERROR;
        }
    }

    private static boolean sinItems(PartidaImportada partida) {
        return partida.jugadores().stream()
                .allMatch(j -> j.equipamiento().items().stream().allMatch(Objects::isNull));
    }

    private Desenlace marcar(BackfillItemsRepositorio.Pendiente p, Desenlace desenlace) {
        try {
            tx.executeWithoutResult(s -> repositorio.marcarRevisada(p.id()));
            return desenlace;
        } catch (RuntimeException e) {
            log.warn("Backfill de ítems: no se pudo marcar la Partida {}: {}", p.id(), e.getClass().getSimpleName());
            return Desenlace.ERROR;
        }
    }
}
