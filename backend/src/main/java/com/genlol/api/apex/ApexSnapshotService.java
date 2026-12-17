package com.genlol.api.apex;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.LigaApexRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.TierApex;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Snapshot Apex (Challenger + Grandmaster + Master) de Solo/Duo y Flex por región (KAN-89, ADR 0005).
 * Sin worker ni cron: cada lectura sirve lo publicado y, si venció el TTL, dispara el refresco sin
 * esperarlo.
 * <ul>
 *   <li>Un único refresco a la vez por región y cola: single-flight local y toma atómica en la base
 *       ({@link ApexRepositorio#tomarRefresco}).</li>
 *   <li>Baja prioridad: {@link RiotClient#ligaApexSiHayCupo} no espera; sin cupo o ante un error se
 *       registra una falla con backoff exponencial y se conserva el snapshot anterior.</li>
 *   <li>Cada región y cola es independiente: una que falla no afecta a las demás.</li>
 *   <li>Solo se acepta la lista cerrada {@link #REGIONES_APEX}.</li>
 * </ul>
 * Los logs llevan región, cola, cantidad, duración y tipo de error: nunca un PUUID ni la clave.
 */
@Service
public class ApexSnapshotService {

    private static final Logger log = LoggerFactory.getLogger(ApexSnapshotService.class);

    /** Regiones con snapshot: LAS, LAN, NA y BR. Cualquier otra se rechaza. */
    public static final Set<Plataforma> REGIONES_APEX = EnumSet.of(Plataforma.LA2, Plataforma.LA1, Plataforma.NA1,
            Plataforma.BR1);

    /** Jugadores por página del leaderboard (KAN-91): fijo, no lo elige el cliente. */
    public static final int TAMANO_LEADERBOARD = 100;

    static final Duration BACKOFF_INICIAL = Duration.ofMinutes(1);
    static final Duration BACKOFF_MAXIMO = Duration.ofMinutes(30);

    private final RiotClient riot;
    private final ApexRepositorio repositorio;
    private final Clock reloj;
    private final Duration ttl;
    private final Duration lease;
    private final TransactionOperations lectura;
    private final ApexEnriquecimientoService enriquecimiento;
    private final ApexResumenService resumen;
    private final Executor ejecutor;
    private final ExecutorService propio;
    private final ConcurrentHashMap<String, Boolean> enCurso = new ConcurrentHashMap<>();

    @Autowired
    public ApexSnapshotService(RiotClient riot, ApexRepositorio repositorio, PlatformTransactionManager tm,
            @Value("${genlol.apex.ttl:1h}") Duration ttl, @Value("${genlol.apex.lease:5m}") Duration lease,
            ApexEnriquecimientoService enriquecimiento, ApexResumenService resumen) {
        this(riot, repositorio, transaccionDeLectura(tm), Clock.systemUTC(), ttl, lease,
                Executors.newVirtualThreadPerTaskExecutor(), enriquecimiento, resumen);
    }

    /** Sin enriquecimiento: solo el snapshot. */
    ApexSnapshotService(RiotClient riot, ApexRepositorio repositorio, TransactionOperations lectura, Clock reloj,
            Duration ttl, Duration lease, Executor ejecutor) {
        this(riot, repositorio, lectura, reloj, ttl, lease, ejecutor, null);
    }

    ApexSnapshotService(RiotClient riot, ApexRepositorio repositorio, TransactionOperations lectura, Clock reloj,
            Duration ttl, Duration lease, Executor ejecutor, ApexEnriquecimientoService enriquecimiento) {
        this(riot, repositorio, lectura, reloj, ttl, lease, ejecutor, enriquecimiento, null);
    }

    /** Con enriquecimiento (KAN-90) y Resumen Apex (KAN-101); cualquiera de los dos puede ser nulo. */
    ApexSnapshotService(RiotClient riot, ApexRepositorio repositorio, TransactionOperations lectura, Clock reloj,
            Duration ttl, Duration lease, Executor ejecutor, ApexEnriquecimientoService enriquecimiento,
            ApexResumenService resumen) {
        this.enriquecimiento = enriquecimiento;
        this.resumen = resumen;
        this.lectura = lectura;
        this.riot = riot;
        this.repositorio = repositorio;
        this.reloj = reloj;
        this.ttl = ttl;
        this.lease = lease;
        this.ejecutor = ejecutor;
        this.propio = ejecutor instanceof ExecutorService servicio ? servicio : null;
    }

    /** Solo lectura y REPEATABLE_READ: estados y jugadores salen de la misma foto aunque se publique en medio. */
    private static TransactionTemplate transaccionDeLectura(PlatformTransactionManager tm) {
        TransactionTemplate plantilla = new TransactionTemplate(tm);
        plantilla.setReadOnly(true);
        plantilla.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return plantilla;
    }

    @PreDestroy
    void cerrar() {
        if (propio != null) {
            propio.shutdownNow();
        }
    }

    /**
     * Lo publicado de la región (o cargando la primera vez). Si venció el TTL de una cola, dispara su
     * refresco en segundo plano y responde sin esperarlo.
     *
     * @throws IllegalArgumentException si la región no tiene snapshot
     */
    public SnapshotApex leer(Plataforma region) {
        if (region == null || !REGIONES_APEX.contains(region)) {
            throw new IllegalArgumentException("Región sin snapshot Apex");
        }
        for (ColaApex cola : ColaApex.values()) {
            refrescarSiVencido(region, cola);
        }
        if (enriquecimiento != null) {
            for (ColaApex cola : ColaApex.values()) {
                enriquecimiento.enriquecerSiCorresponde(region, cola);      // KAN-90: no bloquea, tiene su propio lease
            }
        }
        calcularResumenes();
        return lectura.execute(status -> {
            Map<ColaApex, EstadoColaApex> estados = repositorio.estados(region.codigo());
            return new SnapshotApex(region, estados.get(ColaApex.SOLO), estados.get(ColaApex.FLEX),
                    repositorio.jugadores(region.codigo()));
        });
    }

    /**
     * Una página del leaderboard de la cola (KAN-91): una región o las cuatro mezcladas. Como {@link #leer},
     * dispara en segundo plano el refresco y el enriquecimiento de ambas colas de cada región incluida y
     * responde con lo publicado.
     *
     * @param pagina desde 0; más allá del total devuelve una lista vacía
     * @throws IllegalArgumentException si la región no tiene snapshot
     */
    public LeaderboardApex leaderboard(ColaApex cola, Optional<Plataforma> region, int pagina) {
        return leaderboard(cola, region, pagina, FiltroLeaderboard.SIN_FILTRO);
    }

    /**
     * Como {@link #leaderboard(ColaApex, Optional, int)} con filtro por rol y/o campeón (KAN-102): el total y
     * la página usan la misma condición; con filtro quedan fuera los jugadores sin Resumen Apex.
     */
    public LeaderboardApex leaderboard(ColaApex cola, Optional<Plataforma> region, int pagina,
            FiltroLeaderboard filtro) {
        if (region.isPresent() && !REGIONES_APEX.contains(region.get())) {
            throw new IllegalArgumentException("Región sin snapshot Apex");
        }
        if (pagina < 0) {
            throw new IllegalArgumentException("Página inválida");
        }
        Collection<Plataforma> incluidas = region.isPresent() ? Set.of(region.get()) : REGIONES_APEX;
        for (Plataforma incluida : incluidas) {
            for (ColaApex c : ColaApex.values()) {
                refrescarSiVencido(incluida, c);
            }
            if (enriquecimiento != null) {
                for (ColaApex c : ColaApex.values()) {
                    enriquecimiento.enriquecerSiCorresponde(incluida, c);
                }
            }
        }
        calcularResumenes();
        List<String> codigos = incluidas.stream().map(Plataforma::codigo).sorted().toList();
        int desde = pagina * TAMANO_LEADERBOARD;
        return lectura.execute(status -> {
            Instant masAntiguo = null;
            for (String codigo : codigos) {
                EstadoColaApex estado = repositorio.estados(codigo).get(cola);
                if (estado != null && estado.estado() == EstadoApex.DISPONIBLE && estado.actualizadoEn() != null
                        && (masAntiguo == null || estado.actualizadoEn().isBefore(masAntiguo))) {
                    masAntiguo = estado.actualizadoEn();
                }
            }
            int total = repositorio.totalLeaderboard(cola, codigos, filtro);
            List<FilaLeaderboard> filas = repositorio.paginaLeaderboard(cola, codigos, filtro, desde,
                    TAMANO_LEADERBOARD);
            List<PosicionApex> posiciones = new ArrayList<>(filas.size());
            for (int i = 0; i < filas.size(); i++) {
                posiciones.add(new PosicionApex(desde + i + 1, filas.get(i)));
            }
            return new LeaderboardApex(total, masAntiguo, posiciones);
        });
    }

    /** KAN-101: un ciclo del Resumen Apex por cluster, sin bloquear y con su propio lease global. */
    private void calcularResumenes() {
        if (resumen != null) {
            resumen.calcularSiCorresponde();
        }
    }

    /** No bloquea: si toca refrescar, lo lanza en otro hilo. */
    void refrescarSiVencido(Plataforma region, ColaApex cola) {
        String clave = region.codigo() + ":" + cola.colaId();
        if (enCurso.putIfAbsent(clave, Boolean.TRUE) != null) {
            return;     // single-flight: ya hay uno en esta instancia
        }
        boolean lanzado = false;
        try {
            Instant tomadoEn = reloj.instant();
            if (repositorio.tomarRefresco(region.codigo(), cola.colaId(), tomadoEn, ttl, lease)) {
                ejecutor.execute(() -> {
                    try {
                        refrescar(region, cola, tomadoEn);
                    } finally {
                        enCurso.remove(clave);
                    }
                });
                lanzado = true;
            }
        } catch (RuntimeException e) {
            // La lectura sigue con lo publicado; el próximo pedido reintenta.
            log.warn("No se pudo evaluar el refresco Apex de {} {}: {}", region.codigo(), cola, e.getClass().getSimpleName());
        } finally {
            if (!lanzado) {
                enCurso.remove(clave);
            }
        }
    }

    /** Baja las tres ligas y publica el snapshot nuevo; ante cualquier falla conserva el anterior. Nunca lanza. */
    void refrescar(Plataforma region, ColaApex cola, Instant tomadoEn) {
        long inicio = System.nanoTime();
        try {
            Map<TierApex, LigaApexRiot> ligas = new EnumMap<>(TierApex.class);
            for (TierApex tier : TierApex.values()) {
                Optional<LigaApexRiot> liga = riot.ligaApexSiHayCupo(region, cola, tier);
                if (liga.isEmpty()) {
                    fallar(region, cola, "SinCupo", tomadoEn);
                    return;
                }
                ligas.put(tier, liga.get());
            }
            Collection<FilaApex> filas = MapeoApex.unir(ligas);
            if (filas.isEmpty()) {
                fallar(region, cola, "Vacio", tomadoEn);      // nunca se reemplaza un snapshot por uno vacío
                return;
            }
            repositorio.publicar(region.codigo(), cola.colaId(), filas, reloj.instant(), tomadoEn);
            log.info("Snapshot Apex publicado: región={} cola={} entradas={} duración={} ms", region.codigo(), cola,
                    filas.size(), Duration.ofNanos(System.nanoTime() - inicio).toMillis());
        } catch (RuntimeException e) {
            fallar(region, cola, e.getClass().getSimpleName(), tomadoEn);
        }
    }

    private void fallar(Plataforma region, ColaApex cola, String tipo, Instant tomadoEn) {
        try {
            int fallas = repositorio.fallasConsecutivas(region.codigo(), cola.colaId());
            Instant proximo = reloj.instant().plus(backoff(fallas));
            repositorio.registrarFalla(region.codigo(), cola.colaId(), proximo, tomadoEn);
            log.warn("Snapshot Apex sin refrescar: región={} cola={} error={} fallas={}", region.codigo(), cola, tipo,
                    fallas + 1);
        } catch (RuntimeException e) {
            log.warn("No se pudo registrar la falla del snapshot Apex: región={} cola={} error={}", region.codigo(), cola,
                    e.getClass().getSimpleName());
        }
    }

    /** 1 min × 2^fallas, con tope de 30 min. */
    static Duration backoff(int fallas) {
        Duration espera = BACKOFF_INICIAL.multipliedBy(1L << Math.min(Math.max(0, fallas), 5));
        return espera.compareTo(BACKOFF_MAXIMO) > 0 ? BACKOFF_MAXIMO : espera;
    }
}
