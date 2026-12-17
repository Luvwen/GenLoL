package com.genlol.api.apex;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import com.genlol.api.apex.CalculoResumenApex.PartidaJugada;
import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Calcula de a poco el Resumen Apex (roles y campeones más jugados) de los jugadores del snapshot (KAN-101,
 * ADR 0006). Sin worker ni cron: {@link ApexSnapshotService} lo dispara desde la lectura del Leaderboard y
 * el cliente no controla nada de esto.
 * <ul>
 *   <li>Un ciclo por cluster (las cuatro regiones comparten Match-V5), con un lease global en la base de
 *       {@code lease} (1 minuto) que además fija el intervalo mínimo entre ciclos, y un solo jugador por
 *       ciclo (1 pedido de ids y hasta 10 de detalle).</li>
 *   <li>Jugador: por turnos entre regiones (LAS, LAN, NA, BR) y, dentro de la región, del mejor al peor
 *       ({@link ApexRepositorio#siguienteParaResumen}). Si la región del turno no tiene pendientes, pasa a la
 *       siguiente.</li>
 *   <li>Baja prioridad ({@code ...SiHayCupo}): sin cupo, un 429, el circuito abierto o la clave inválida
 *       cortan el ciclo sin culpar al jugador y lo ya pedido se descarta. Un 404, una respuesta inservible o
 *       un 5xx le suman una falla con backoff (10 min × 2^fallas, tope 24 h) en columnas propias.</li>
 *   <li>Con el interruptor {@code genlol.apex.roles-campeones.habilitado} apagado no se llama a Riot.</li>
 * </ul>
 * Los logs llevan región, contadores y tipo de error: nunca un PUUID, un id de partida ni la clave.
 */
@Service
public class ApexResumenService {

    private static final Logger log = LoggerFactory.getLogger(ApexResumenService.class);

    /** Orden de los turnos: LAS, LAN, NA y BR. */
    static final List<Plataforma> TURNOS = List.of(Plataforma.LA2, Plataforma.LA1, Plataforma.NA1, Plataforma.BR1);

    private enum Resultado { GUARDADO, FALLA, CORTE }

    private final RiotClient riot;
    private final ApexRepositorio repositorio;
    private final Clock reloj;
    private final boolean habilitado;
    private final Duration ttl;
    private final Duration lease;
    private final int partidas;
    private final int minimo;
    private final Executor ejecutor;
    private final ExecutorService propio;
    private final AtomicBoolean enCurso = new AtomicBoolean();

    @Autowired
    public ApexResumenService(RiotClient riot, ApexRepositorio repositorio,
            @Value("${genlol.apex.roles-campeones.habilitado:true}") boolean habilitado,
            @Value("${genlol.apex.roles-campeones.ttl:3d}") Duration ttl,
            @Value("${genlol.apex.roles-campeones.lease:1m}") Duration lease,
            @Value("${genlol.apex.roles-campeones.partidas:10}") int partidas,
            @Value("${genlol.apex.roles-campeones.minimo:5}") int minimo) {
        this(riot, repositorio, Clock.systemUTC(), habilitado, ttl, lease, partidas, minimo,
                Executors.newVirtualThreadPerTaskExecutor());
    }

    ApexResumenService(RiotClient riot, ApexRepositorio repositorio, Clock reloj, boolean habilitado, Duration ttl,
            Duration lease, int partidas, int minimo, Executor ejecutor) {
        this.riot = riot;
        this.repositorio = repositorio;
        this.reloj = reloj;
        this.habilitado = habilitado;
        this.ttl = ttl;
        this.lease = lease;
        this.partidas = Math.max(1, Math.min(partidas, 10));
        this.minimo = minimo;
        this.ejecutor = ejecutor;
        this.propio = ejecutor instanceof ExecutorService servicio ? servicio : null;
    }

    @PreDestroy
    void cerrar() {
        if (propio != null) {
            propio.shutdownNow();
        }
    }

    /** No bloquea: si toca un ciclo (pasó el lease global), lo lanza en otro hilo. Nunca lanza. */
    void calcularSiCorresponde() {
        if (!habilitado || !enCurso.compareAndSet(false, true)) {
            return;     // apagado, o single-flight: ya hay un ciclo en esta instancia
        }
        boolean lanzado = false;
        try {
            Optional<Integer> turno = repositorio.tomarCicloResumen(reloj.instant(), lease);
            if (turno.isPresent()) {
                int primero = turno.get();
                ejecutor.execute(() -> {
                    try {
                        ciclo(primero);
                    } finally {
                        enCurso.set(false);
                    }
                });
                lanzado = true;
            }
        } catch (RuntimeException e) {
            log.warn("No se pudo evaluar el Resumen Apex: {}", e.getClass().getSimpleName());
        } finally {
            if (!lanzado) {
                enCurso.set(false);
            }
        }
    }

    /** Un ciclo: un jugador, empezando por la región del turno. Nunca lanza. */
    void ciclo(int turno) {
        long inicio = System.nanoTime();
        try {
            Instant ahora = reloj.instant();
            for (int i = 0; i < TURNOS.size(); i++) {
                int indice = Math.floorMod(turno + i, TURNOS.size());
                Plataforma region = TURNOS.get(indice);
                Optional<String> puuid = repositorio.siguienteParaResumen(region.codigo(), ahora, ttl);
                if (puuid.isPresent()) {
                    Resultado resultado = resumir(puuid.get(), region);
                    if (resultado != Resultado.CORTE) {
                        // Un corte (sin cupo o 429) no avanza el turno: el mismo jugador se retoma entero en el próximo ciclo.
                        repositorio.guardarTurnoResumen((indice + 1) % TURNOS.size());
                    }
                    log.info("Resumen Apex: región={} resultado={} duración={} ms", region.codigo(), resultado,
                            Duration.ofNanos(System.nanoTime() - inicio).toMillis());
                    return;
                }
            }
            log.info("Resumen Apex: sin jugadores pendientes");
        } catch (RuntimeException e) {
            log.warn("Resumen Apex interrumpido: error={}", e.getClass().getSimpleName());
        }
    }

    /** Los ids y el detalle de las últimas partidas ranked del jugador, y su resumen. Las excepciones de la base suben. */
    private Resultado resumir(String puuid, Plataforma region) {
        List<PartidaJugada> jugadas = new ArrayList<>();
        try {
            Optional<List<String>> ids = riot.idsDePartidasRankedSiHayCupo(puuid, region, partidas);
            if (ids.isEmpty()) {
                return Resultado.CORTE;
            }
            for (String id : ids.get().stream().distinct().limit(partidas).toList()) {
                Optional<PartidaRiot> partida = riot.partidaSiHayCupo(id, region);
                if (partida.isEmpty()) {
                    return Resultado.CORTE;      // sin cupo: se descarta lo pedido y se retoma entero
                }
                jugada(partida.get(), puuid).ifPresent(jugadas::add);
            }
        } catch (RiotException.NoDisponible e) {
            return e.frenado() ? Resultado.CORTE : fallar(puuid);       // 429 y circuito abierto cortan; 5xx y red, falla
        } catch (RiotException.NoEncontrado | RiotException.SolicitudRechazada | IllegalArgumentException e) {
            return fallar(puuid);
        } catch (RiotException e) {
            return Resultado.CORTE;     // clave inválida: no es culpa del jugador
        }
        ResumenApex resumen = CalculoResumenApex.calcular(jugadas, minimo);
        repositorio.guardarResumen(puuid, resumen, reloj.instant());
        return Resultado.GUARDADO;
    }

    private Resultado fallar(String puuid) {
        repositorio.registrarFallaResumen(puuid, reloj.instant());
        return Resultado.FALLA;
    }

    /** Solo la fila del jugador: posición, campeón, cola y fecha. Una partida sin esos datos se descarta. */
    private static Optional<PartidaJugada> jugada(PartidaRiot partida, String puuid) {
        if (partida.info() == null || partida.info().participants() == null) {
            return Optional.empty();
        }
        return partida.info().participants().stream()
                .filter(p -> p != null && puuid.equals(p.puuid()))
                .findFirst()
                .map(p -> new PartidaJugada(partida.info().queueId(), p.teamPosition(), p.championId(),
                        partida.info().gameStartTimestamp()));
    }
}
