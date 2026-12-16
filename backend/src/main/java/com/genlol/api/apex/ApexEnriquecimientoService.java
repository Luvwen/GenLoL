package com.genlol.api.apex;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.CuentaRiot;
import com.genlol.api.riot.InvocadorRiot;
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
 * Completa de a poco el Riot ID y el ícono de los jugadores del snapshot Apex (KAN-90, ADR 0005). Las
 * listas de League-v4 solo traen PUUID. Sin worker ni cron: {@link ApexSnapshotService#leer} lo dispara y
 * el cliente no controla nada de esto.
 * <ul>
 *   <li>Un ciclo procesa como máximo {@code tope-por-ciclo} jugadores, del mejor al peor posicionado
 *       (hasta 2 llamadas cada uno: account-v1 por PUUID y summoner-v4).</li>
 *   <li>Siempre baja prioridad ({@code ...SiHayCupo}): sin cupo el ciclo se corta y el 30% de cada ventana
 *       queda para las búsquedas. Un 429, el circuito abierto o una clave inválida también cortan el ciclo,
 *       sin marcar falla a nadie. Un 5xx o error de red corta el ciclo pero le suma una falla al jugador
 *       (backoff), para que no quede primero de la cola bloqueando a los demás.</li>
 *   <li>Un 404 u otra respuesta inservible de un jugador le suma una falla con backoff y el ciclo sigue.</li>
 *   <li>Un dato inválido o faltante nunca pisa uno guardado.</li>
 *   <li>Un ciclo a la vez por región en la instancia (single-flight) y por región y cola entre
 *       instancias ({@link ApexRepositorio#tomarEnriquecimiento}), con un intervalo mínimo entre ciclos.</li>
 * </ul>
 * Los logs llevan región, cola, cantidades y tipo de error: nunca un PUUID, un Riot ID ni la clave.
 */
@Service
public class ApexEnriquecimientoService {

    private static final Logger log = LoggerFactory.getLogger(ApexEnriquecimientoService.class);

    static final int MAXIMO_NOMBRE = 32;
    static final int MAXIMO_ETIQUETA = 8;

    private enum Resultado { COMPLETO, FALLA_DEL_JUGADOR, CORTAR }

    private final RiotClient riot;
    private final ApexRepositorio repositorio;
    private final Clock reloj;
    private final int topePorCiclo;
    private final Duration ttl;
    private final Duration lease;
    private final Executor ejecutor;
    private final ExecutorService propio;
    private final ConcurrentHashMap<String, Boolean> enCurso = new ConcurrentHashMap<>();

    @Autowired
    public ApexEnriquecimientoService(RiotClient riot, ApexRepositorio repositorio,
            @Value("${genlol.apex.enriquecimiento.tope-por-ciclo:10}") int topePorCiclo,
            @Value("${genlol.apex.enriquecimiento.ttl:7d}") Duration ttl,
            @Value("${genlol.apex.enriquecimiento.lease:2m}") Duration lease) {
        this(riot, repositorio, Clock.systemUTC(), topePorCiclo, ttl, lease, Executors.newVirtualThreadPerTaskExecutor());
    }

    ApexEnriquecimientoService(RiotClient riot, ApexRepositorio repositorio, Clock reloj, int topePorCiclo,
            Duration ttl, Duration lease, Executor ejecutor) {
        this.riot = riot;
        this.repositorio = repositorio;
        this.reloj = reloj;
        this.topePorCiclo = topePorCiclo;
        this.ttl = ttl;
        this.lease = lease;
        this.ejecutor = ejecutor;
        this.propio = ejecutor instanceof ExecutorService servicio ? servicio : null;
    }

    @PreDestroy
    void cerrar() {
        if (propio != null) {
            propio.shutdownNow();
        }
    }

    /** No bloquea: si toca un ciclo (hay snapshot, pasó el intervalo mínimo), lo lanza en otro hilo. Nunca lanza. */
    void enriquecerSiCorresponde(Plataforma region, ColaApex cola) {
        if (topePorCiclo < 1) {
            return;
        }
        String clave = region.codigo();      // por región: Solo/Duo y Flex comparten jugadores, no se pisan
        if (enCurso.putIfAbsent(clave, Boolean.TRUE) != null) {
            return;     // single-flight: ya hay un ciclo en esta instancia
        }
        boolean lanzado = false;
        try {
            Instant tomadoEn = reloj.instant();
            if (repositorio.tomarEnriquecimiento(region.codigo(), cola.colaId(), tomadoEn, lease)) {
                ejecutor.execute(() -> {
                    try {
                        ciclo(region, cola);
                    } finally {
                        enCurso.remove(clave);
                    }
                });
                lanzado = true;
            }
        } catch (RuntimeException e) {
            log.warn("No se pudo evaluar el enriquecimiento Apex de {} {}: {}", region.codigo(), cola,
                    e.getClass().getSimpleName());
        } finally {
            if (!lanzado) {
                enCurso.remove(clave);
            }
        }
    }

    /** Un ciclo: hasta {@code topePorCiclo} jugadores en orden de posición. Nunca lanza. */
    void ciclo(Plataforma region, ColaApex cola) {
        long inicio = System.nanoTime();
        int completos = 0;
        int fallidos = 0;
        boolean cortado = false;
        try {
            List<String> pendientes = repositorio.pendientesDeEnriquecer(region.codigo(), cola.colaId(),
                    reloj.instant(), ttl, topePorCiclo);
            for (String puuid : pendientes) {
                Resultado resultado = enriquecer(puuid, region);
                if (resultado == Resultado.CORTAR) {
                    cortado = true;
                    break;
                }
                if (resultado == Resultado.COMPLETO) {
                    completos++;
                } else {
                    fallidos++;
                }
            }
            log.info("Enriquecimiento Apex: región={} cola={} completos={} fallidos={} cortado={} duración={} ms",
                    region.codigo(), cola, completos, fallidos, cortado,
                    Duration.ofNanos(System.nanoTime() - inicio).toMillis());
        } catch (RuntimeException e) {
            log.warn("Enriquecimiento Apex interrumpido: región={} cola={} error={}", region.codigo(), cola,
                    e.getClass().getSimpleName());
        }
    }

    /** Account-v1 y luego Summoner-v4 de un jugador. Las excepciones de la base suben y cortan el ciclo. */
    private Resultado enriquecer(String puuid, Plataforma region) {
        Optional<CuentaRiot> cuenta;
        try {
            cuenta = riot.cuentaPorPuuidSiHayCupo(puuid, region);
        } catch (RiotException.NoEncontrado | RiotException.RespuestaInvalida | RiotException.SolicitudRechazada
                | IllegalArgumentException e) {
            return fallar(puuid);
        } catch (RiotException e) {
            return cortarOFallar(puuid, e);
        }
        if (cuenta.isEmpty()) {
            return Resultado.CORTAR;        // sin cupo
        }
        String nombre = nombreValido(cuenta.get().gameName(), MAXIMO_NOMBRE);
        String etiqueta = nombreValido(cuenta.get().tagLine(), MAXIMO_ETIQUETA);
        if (nombre == null || etiqueta == null) {
            return fallar(puuid);
        }
        repositorio.guardarCuenta(puuid, nombre, etiqueta);

        Optional<InvocadorRiot> invocador;
        try {
            invocador = riot.invocadorSiHayCupo(puuid, region);
        } catch (RiotException.NoEncontrado | RiotException.RespuestaInvalida | RiotException.SolicitudRechazada e) {
            return fallar(puuid);       // el Riot ID quedó guardado; el ícono se reintenta con backoff
        } catch (RiotException e) {
            return cortarOFallar(puuid, e);
        }
        if (invocador.isEmpty()) {
            return Resultado.CORTAR;
        }
        repositorio.guardarIcono(puuid, invocador.get().iconoValido(), reloj.instant());
        return Resultado.COMPLETO;
    }

    /**
     * 429 o circuito abierto (el host ya quedó frenado) y clave inválida: se corta sin culpar al jugador. Un
     * 5xx o error de red le suma una falla con backoff (si no, el jugador quedaría primero de la cola y
     * bloquearía a todos) y también corta, para no insistirle a un Riot caído.
     */
    private Resultado cortarOFallar(String puuid, RiotException e) {
        if (e instanceof RiotException.NoDisponible noDisponible && !noDisponible.frenado()) {
            fallar(puuid);
        }
        return Resultado.CORTAR;
    }

    private Resultado fallar(String puuid) {
        repositorio.registrarFalla(puuid, reloj.instant());
        return Resultado.FALLA_DEL_JUGADOR;
    }

    /** El texto recortado si es un nombre razonable (no vacío, sin caracteres de control, dentro del largo); si no, nulo. */
    static String nombreValido(String texto, int maximo) {
        if (texto == null) {
            return null;
        }
        String recortado = texto.strip();
        if (recortado.isEmpty() || recortado.length() > maximo || recortado.codePoints().anyMatch(Character::isISOControl)) {
            return null;
        }
        return recortado;
    }
}
