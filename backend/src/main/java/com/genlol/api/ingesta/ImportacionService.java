package com.genlol.api.ingesta;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import com.genlol.api.riot.CuentaRiot;
import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;
import com.genlol.api.riot.RiotId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Importación inicial de un Perfil: resolver el Riot ID, crear el Perfil y guardar sus últimas
 * Partidas. Cada Partida se guarda en su propia transacción (nunca queda a medias) y de forma
 * idempotente (upsert por id de Riot), así que una importación cortada se puede repetir.
 *
 * <p>Un Perfil ya importado (con última Actualización) no se reimporta: traer Partidas nuevas es
 * la Actualización a demanda (KAN-14). Si la importación anterior se cortó, se completa.
 */
@Service
public class ImportacionService {

    private static final Logger log = LoggerFactory.getLogger(ImportacionService.class);

    public record Resultado(long perfilId, boolean yaImportado, int partidasNuevas) {
    }

    private final RiotClient riot;
    private final IngestaRepositorio repositorio;
    private final TransactionTemplate tx;
    private final IngestaProperties props;
    private final Clock reloj;
    private final Semaphore cupos;
    private final CacheNoEncontrados noEncontrados;

    @Autowired
    public ImportacionService(RiotClient riot, IngestaRepositorio repositorio, TransactionTemplate tx,
            IngestaProperties props) {
        this(riot, repositorio, tx, props, Clock.systemUTC());
    }

    ImportacionService(RiotClient riot, IngestaRepositorio repositorio, TransactionTemplate tx,
            IngestaProperties props, Clock reloj) {
        this.riot = riot;
        this.repositorio = repositorio;
        this.tx = tx;
        this.props = props;
        this.reloj = reloj;
        this.cupos = new Semaphore(props.importacionesSimultaneas(), true);
        this.noEncontrados = new CacheNoEncontrados(props.ttlNoEncontrado(), reloj);
    }

    /**
     * @throws IngestaException.PerfilNoEncontrado si el Riot ID no existe (no se guarda nada)
     * @throws IngestaException.Reintentable si Riot falla o no hay cupo; lo guardado se conserva
     */
    public Resultado importarPrimeraVez(RiotId riotId, Plataforma plataforma) {
        if (noEncontrados.contiene(riotId, plataforma)) {
            throw new IngestaException.PerfilNoEncontrado();
        }
        CuentaRiot cuenta;
        try {
            cuenta = riot.cuentaPorRiotId(riotId, plataforma);
        } catch (RiotException.NoEncontrado e) {
            noEncontrados.agregar(riotId, plataforma);
            throw new IngestaException.PerfilNoEncontrado();
        } catch (RiotException e) {
            throw new IngestaException.Reintentable("No se pudo consultar a Riot, reintentar más tarde", e);
        }

        var existente = repositorio.perfilPorPuuid(cuenta.puuid());
        if (existente.isPresent() && existente.get().ultimaActualizacion() != null) {
            return new Resultado(existente.get().id(), true, 0);
        }

        if (!tomarCupo()) {
            throw new IngestaException.Reintentable("Hay muchas importaciones en curso, reintentar en unos segundos", null);
        }
        try {
            long perfilId = tx.execute(s -> repositorio.guardarPerfilBuscado(cuenta.puuid(), plataforma.codigo(),
                    riotId.nombre(), riotId.etiqueta()));
            int nuevas = importarPartidas(cuenta.puuid(), plataforma);
            tx.executeWithoutResult(s -> repositorio.marcarActualizado(perfilId, reloj.instant()));
            return new Resultado(perfilId, false, nuevas);
        } finally {
            cupos.release();
        }
    }

    private int importarPartidas(String puuid, Plataforma plataforma) {
        try {
            List<String> ids = riot.idsDePartidas(puuid, plataforma, 0, props.partidasIniciales());
            Set<String> guardadas = repositorio.partidasGuardadas(ids);
            int nuevas = 0;
            for (String id : MapeoPartida.pendientes(ids, guardadas)) {
                PartidaRiot detalle = riot.partida(id, plataforma);
                var partida = MapeoPartida.mapear(id, plataforma, detalle);
                if (partida.isEmpty()) {
                    log.warn("Partida {} descartada: datos de Riot inválidos", id);
                    continue;
                }
                try {
                    if (Boolean.TRUE.equals(tx.execute(s -> repositorio.guardarPartida(partida.get())))) {
                        nuevas++;
                    }
                } catch (DataIntegrityViolationException e) {
                    // La base rechazó la Partida (p. ej. cantidad de Participantes): se descarta entera.
                    log.warn("Partida {} descartada: no cumple las reglas del modelo", id);
                }
            }
            return nuevas;
        } catch (RiotException.NoEncontrado e) {
            // Riot dejó de encontrar al jugador o una Partida a mitad: se corta, lo guardado queda.
            throw new IngestaException.Reintentable("Riot no devolvió todas las Partidas, reintentar más tarde", e);
        } catch (RiotException e) {
            throw new IngestaException.Reintentable("Riot falló durante la importación, reintentar más tarde", e);
        }
    }

    private boolean tomarCupo() {
        try {
            return cupos.tryAcquire(props.esperaPorTurno().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
