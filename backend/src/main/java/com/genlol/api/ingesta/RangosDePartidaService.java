package com.genlol.api.ingesta;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RangoRiot;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Rango Solo/Duo de los Participantes de una Partida guardada, bajo demanda (KAN-79; reemplaza la
 * decisión "sin rango de terceros" de KAN-44 y KAN-37). Cuida la cuota de Riot, que es de las
 * búsquedas:
 * <ul>
 *   <li>Solo se piden PUUID de Participantes de la Partida guardada, leídos de la base.</li>
 *   <li>Primero el último registro de {@code rango_registro} si tiene menos de 1 h; después una caché
 *       en memoria por PUUID (1 h; los errores, 1 min) con tamaño máximo; recién entonces Riot.</li>
 *   <li>Una sola llamada por PUUID a la vez (single-flight por instancia).</li>
 *   <li>Baja prioridad: {@link RiotClient#rangosSiHayCupo} no espera ni reintenta; sin cupo
 *       inmediato, con el circuito abierto o ante cualquier error, ese rango queda nulo.</li>
 *   <li>Lo obtenido se registra en {@code rango_registro} con el mismo dedupe que las búsquedas.</li>
 * </ul>
 * Nunca falla por un rango: lo que no se pudo obtener va como nulo. Los logs no llevan PUUID.
 */
@Service
public class RangosDePartidaService {

    private static final Logger log = LoggerFactory.getLogger(RangosDePartidaService.class);

    /** Cola Solo/Duo en el catálogo {@code cola}. */
    static final int COLA_SOLO_DUO = 420;
    static final Duration TTL = Duration.ofHours(1);
    static final Duration TTL_ERROR = Duration.ofMinutes(1);
    static final int MAXIMO_CACHE = 5_000;
    /** Tope de espera total de la respuesta: lo que no llegó a tiempo queda nulo. */
    static final Duration ESPERA_MAXIMA = Duration.ofSeconds(8);

    /** Un Participante con su rango Solo/Duo; tier, división y LP nulos si no se pudo obtener o no tiene. */
    public record RangoParticipante(int posicion, String nombre, String etiqueta, String tier, String division,
            Integer lp, Integer nivelInvocador) {
    }

    /** Rango de un PUUID; {@code rango} nulo = sin rango o no se pudo obtener. */
    record Resultado(RangoImportado rango) {
        static final Resultado DESCONOCIDO = new Resultado(null);
    }

    private record Entrada(Resultado resultado, Instant vence) {
    }

    private final RiotClient riot;
    private final IngestaRepositorio repositorio;
    private final TransactionTemplate tx;
    private final Clock reloj;
    private final ExecutorService ejecutor = Executors.newVirtualThreadPerTaskExecutor();
    private final int maximoCache;
    private final Map<String, Entrada> cache;
    private final ConcurrentHashMap<String, CompletableFuture<Resultado>> enCurso = new ConcurrentHashMap<>();

    @Autowired
    public RangosDePartidaService(RiotClient riot, IngestaRepositorio repositorio, TransactionTemplate tx) {
        this(riot, repositorio, tx, Clock.systemUTC(), MAXIMO_CACHE);
    }

    RangosDePartidaService(RiotClient riot, IngestaRepositorio repositorio, TransactionTemplate tx, Clock reloj,
            int maximoCache) {
        this.riot = riot;
        this.repositorio = repositorio;
        this.tx = tx;
        this.reloj = reloj;
        this.maximoCache = maximoCache;
        // Evicción de la entrada más vieja al llegar al máximo (orden de inserción).
        this.cache = java.util.Collections.synchronizedMap(new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Entrada> eldest) {
                return size() > RangosDePartidaService.this.maximoCache;
            }
        });
    }

    @PreDestroy
    void cerrar() {
        ejecutor.shutdownNow();
    }

    /**
     * @return un elemento por Participante, o vacío si la Partida no está guardada
     */
    public Optional<List<RangoParticipante>> deLaPartida(String riotId) {
        List<IngestaRepositorio.ParticipanteDePartida> participantes = repositorio.participantesDePartida(riotId);
        if (participantes.isEmpty()) {
            return Optional.empty();
        }
        Plataforma plataforma = Plataforma.desdeCodigo(participantes.getFirst().region()).orElse(null);
        List<CompletableFuture<Resultado>> tareas = new ArrayList<>();
        for (IngestaRepositorio.ParticipanteDePartida p : participantes) {
            tareas.add(plataforma == null ? CompletableFuture.completedFuture(Resultado.DESCONOCIDO)
                    : CompletableFuture.supplyAsync(() -> rangoDe(p, plataforma), ejecutor));
        }
        long limite = System.nanoTime() + ESPERA_MAXIMA.toNanos();
        List<RangoParticipante> respuesta = new ArrayList<>();
        for (int i = 0; i < participantes.size(); i++) {
            IngestaRepositorio.ParticipanteDePartida p = participantes.get(i);
            Resultado r = esperar(tareas.get(i), limite);
            RangoImportado rango = r.rango();
            respuesta.add(new RangoParticipante(p.posicion(), p.nombre(), p.etiqueta(), rango == null ? null : rango.tier(),
                    rango == null ? null : rango.division(), rango == null ? null : rango.lp(), p.nivelInvocador()));
        }
        return Optional.of(List.copyOf(respuesta));
    }

    private static Resultado esperar(CompletableFuture<Resultado> tarea, long limiteNanos) {
        try {
            return tarea.get(Math.max(0, limiteNanos - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Resultado.DESCONOCIDO;
        } catch (Exception e) {
            return Resultado.DESCONOCIDO;       // timeout o error inesperado: ese rango queda nulo
        }
    }

    /** Rango de un Participante; nunca lanza. */
    Resultado rangoDe(IngestaRepositorio.ParticipanteDePartida p, Plataforma plataforma) {
        try {
            Resultado enMemoria = enCache(p.puuid());
            if (enMemoria != null) {
                return enMemoria;
            }
            CompletableFuture<Resultado> mio = new CompletableFuture<>();
            CompletableFuture<Resultado> otro = enCurso.putIfAbsent(p.puuid(), mio);
            if (otro != null) {
                return otro.get(ESPERA_MAXIMA.toNanos(), TimeUnit.NANOSECONDS);     // single-flight
            }
            Resultado resultado = Resultado.DESCONOCIDO;
            try {
                Resultado otraVez = enCache(p.puuid());
                resultado = otraVez != null ? otraVez : consultar(p, plataforma);
            } catch (RuntimeException e) {
                log.warn("Rango de un Participante no disponible: {}", e.getClass().getSimpleName());
            } finally {
                mio.complete(resultado);
                enCurso.remove(p.puuid(), mio);
            }
            return resultado;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Resultado.DESCONOCIDO;
        } catch (Exception e) {
            return Resultado.DESCONOCIDO;
        }
    }

    private Resultado consultar(IngestaRepositorio.ParticipanteDePartida p, Plataforma plataforma) {
        try {
            Optional<IngestaRepositorio.RangoGuardado> reciente =
                    repositorio.rangoReciente(p.perfilId(), COLA_SOLO_DUO, TTL);
            if (reciente.isPresent()) {
                // Vence una hora después del registro, no una hora después de leerlo.
                return guardar(p.puuid(), new Resultado(reciente.get().rango()), reciente.get().registradoEn().plus(TTL));
            }
        } catch (DataAccessException e) {
            log.warn("No se pudo leer el rango guardado de un Participante");
        }
        Optional<List<RangoRiot>> entradas;
        try {
            entradas = riot.rangosSiHayCupo(p.puuid(), plataforma);
        } catch (RiotException.NoEncontrado e) {
            return guardar(p.puuid(), new Resultado(null), reloj.instant().plus(TTL));          // cuenta sin League: sin rango
        } catch (RiotException e) {
            log.warn("Rango de un Participante no disponible: Riot falló");
            return guardar(p.puuid(), Resultado.DESCONOCIDO, reloj.instant().plus(TTL_ERROR));
        }
        if (entradas.isEmpty()) {
            return Resultado.DESCONOCIDO;       // sin cupo inmediato: no se cachea, se reintenta en la próxima
        }
        List<RangoImportado> mapeados = MapeoRango.mapear(entradas.get());
        try {
            tx.executeWithoutResult(s -> mapeados.forEach(r -> repositorio.registrarRango(p.perfilId(), r)));
        } catch (DataAccessException | TransactionException e) {
            log.warn("No se pudo guardar el rango de un Participante");
        }
        RangoImportado soloDuo = mapeados.stream().filter(r -> r.colaId() == COLA_SOLO_DUO).findFirst().orElse(null);
        return guardar(p.puuid(), new Resultado(soloDuo), reloj.instant().plus(TTL));
    }

    private Resultado enCache(String puuid) {
        Entrada e = cache.get(puuid);
        if (e == null) {
            return null;
        }
        if (!reloj.instant().isBefore(e.vence())) {
            cache.remove(puuid, e);
            return null;
        }
        return e.resultado();
    }

    private Resultado guardar(String puuid, Resultado resultado, Instant vence) {
        cache.put(puuid, new Entrada(resultado, vence));
        return resultado;
    }
}
