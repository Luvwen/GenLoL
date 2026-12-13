package com.genlol.api.ingesta;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import com.genlol.api.ingesta.RecorridoBackfill.Desenlace;
import com.genlol.api.riot.Dormidor;
import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Backfill de la build (KAN-69): runas completas, orden de compra y habilidades de las Partidas
 * guardadas sin ellos. Lo lanza solo {@link BackfillComando} (perfil "backfill"): no hay ruta HTTP.
 * Mismas garantías que {@link BackfillItemsService}: una transacción por Partida, reanudable,
 * idempotente, solo agrega, y se detiene si Riot rechaza la key o no responde varias veces seguidas. Comparte su
 * bloqueo: los dos gastan la misma cuota y no corren a la vez.
 *
 * <p>Son dos pedidos por Partida (detalle y cronología), los dos dentro del presupuesto.
 */
@Service
public class BackfillBuildService {

    private static final Logger log = LoggerFactory.getLogger(BackfillBuildService.class);
    private static final String NOMBRE = "Backfill de la build";
    /** Partidas seguidas con Riot sin responder antes de cortar: una sola con problemas no traba al resto. */
    private static final int FALLOS_PARA_DETENER = 3;

    private final BackfillBuildRepositorio repositorio;
    private final BackfillItemsRepositorio bloqueos;
    private final RiotClient riot;
    private final TransactionOperations tx;
    private final BackfillBuildProperties props;
    private final Dormidor dormidor;

    @Autowired
    BackfillBuildService(BackfillBuildRepositorio repositorio, BackfillItemsRepositorio bloqueos, RiotClient riot,
            TransactionOperations tx, BackfillBuildProperties props) {
        this(repositorio, bloqueos, riot, tx, props, Dormidor.REAL);
    }

    BackfillBuildService(BackfillBuildRepositorio repositorio, BackfillItemsRepositorio bloqueos, RiotClient riot,
            TransactionOperations tx, BackfillBuildProperties props, Dormidor dormidor) {
        this.repositorio = repositorio;
        this.bloqueos = bloqueos;
        this.riot = riot;
        this.tx = tx;
        this.props = props;
        this.dormidor = dormidor;
    }

    /** @return vacío si ya hay otra corrida en curso, de este backfill o del de ítems */
    public Optional<BackfillItemsService.Resultado> correr(BackfillItemsService.Opciones opciones) {
        Optional<BackfillItemsRepositorio.Bloqueo> bloqueo = bloqueos.bloquear();
        if (bloqueo.isEmpty()) {
            log.warn("{}: ya hay otra corrida en curso", NOMBRE);
            return Optional.empty();
        }
        try (BackfillItemsRepositorio.Bloqueo b = bloqueo.get()) {
            return Optional.of(new RecorridoBackfill(NOMBRE, repositorio::contarPendientes, repositorio::pendientes,
                    this::completar, pausa(), props.lote(), FALLOS_PARA_DETENER, dormidor).recorrer(opciones));
        }
    }

    /** Entre un pedido y otro. */
    private Duration pausa() {
        return Duration.ofMillis(60_000L / props.presupuestoPorMinuto());
    }

    private Desenlace completar(BackfillItemsRepositorio.Pendiente p) {
        Optional<Plataforma> region = Plataforma.desdeCodigo(p.region());
        if (region.isEmpty()) {
            log.warn("{}: Partida {} con región desconocida, se omite", NOMBRE, p.id());
            return omitir(p);
        }
        Optional<PartidaImportada> partida;
        try {
            PartidaRiot detalle = riot.partida(p.riotId(), region.get());
            partida = MapeoPartida.mapear(p.riotId(), region.get(), detalle);
            if (partida.isEmpty()) {
                log.warn("{}: datos de Riot inválidos para la Partida {}, se omite", NOMBRE, p.id());
                return omitir(p);
            }
            dormidor.dormir(pausa());
            partida = Optional.of(partida.get().conOrdenes(ordenes(p, region.get())));
        } catch (RiotException.NoEncontrado e) {
            log.info("{}: Riot ya no tiene la Partida {}, se omite", NOMBRE, p.id());
            return omitir(p);
        } catch (RiotException.RespuestaInvalida e) {
            log.warn("{}: respuesta de Riot inválida para la Partida {}, queda para otra corrida", NOMBRE, p.id());
            return Desenlace.ERROR;
        } catch (RiotException.NoDisponible e) {
            log.warn("{}: Riot no respondió por la Partida {}, queda para otra corrida", NOMBRE, p.id());
            return Desenlace.NO_DISPONIBLE;
        } catch (RiotException.ClaveInvalida e) {
            log.warn("{}: se detiene en la Partida {}: {}", NOMBRE, p.id(), e.getClass().getSimpleName());
            return Desenlace.DETENER;
        } catch (RiotException | IllegalArgumentException e) {
            log.warn("{}: Partida {} rechazada por Riot ({}), queda para otra corrida", NOMBRE, p.id(),
                    e.getClass().getSimpleName());
            return Desenlace.ERROR;
        }
        return guardar(p, partida.get());
    }

    /** Vacío si Riot ya no tiene la cronología o no sirve: se guardan igual las runas del detalle. */
    private Map<String, OrdenDeBuild> ordenes(BackfillItemsRepositorio.Pendiente p, Plataforma plataforma) {
        try {
            return OrdenDeBuild.de(p.riotId(), riot.cronologia(p.riotId(), plataforma));
        } catch (RiotException.NoEncontrado | RiotException.SolicitudRechazada | RiotException.RespuestaInvalida e) {
            return Map.of();
        }
    }

    private Desenlace guardar(BackfillItemsRepositorio.Pendiente p, PartidaImportada partida) {
        try {
            Integer completados = tx.execute(s -> repositorio.completar(p.id(), partida));
            if (completados == null || completados == 0) {
                // Ningún PUUID de Riot coincide con los guardados: no se marca, queda para revisar.
                log.warn("{}: ningún Participante de la Partida {} coincide con Riot, queda pendiente", NOMBRE, p.id());
                return Desenlace.ERROR;
            }
            if (partida.ordenes().isEmpty()) {
                log.info("{}: Riot no tiene la cronología de la Partida {}, queda solo con runas", NOMBRE, p.id());
                return Desenlace.OMITIDA;
            }
            return Desenlace.COMPLETADA;
        } catch (RuntimeException e) {
            log.warn("{}: no se pudo guardar la Partida {}: {}", NOMBRE, p.id(), e.getClass().getSimpleName());
            return Desenlace.ERROR;
        }
    }

    private Desenlace omitir(BackfillItemsRepositorio.Pendiente p) {
        try {
            tx.executeWithoutResult(s -> repositorio.marcarRevisada(p.id()));
            return Desenlace.OMITIDA;
        } catch (RuntimeException e) {
            log.warn("{}: no se pudo marcar la Partida {}: {}", NOMBRE, p.id(), e.getClass().getSimpleName());
            return Desenlace.ERROR;
        }
    }
}
