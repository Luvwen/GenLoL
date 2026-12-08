package com.genlol.api.evaluacion;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Recalcula las Notas, Puestos y Desgloses de todas las Partidas evaluables con la Fórmula vigente
 * (KAN-19, ADR 0002). Corre dentro de la API al arrancar, sin worker ni scheduler (ADR 0004): una
 * versión nueva llega con una migración, y el despliegue la publica.
 * <ul>
 * <li>Reanudable e idempotente: cada Partida se evalúa en su propia transacción (upsert), y solo
 * se buscan las que todavía no tienen Evaluación con la versión vigente.</li>
 * <li>Consistente: la lectura usa la versión recalculada más reciente; la vigente pasa a ser la de
 * lectura recién cuando no queda ninguna Partida pendiente.</li>
 * <li>Tolerante a fallos pasajeros: si al terminar una pasada quedan pendientes (una Partida falló,
 * u otra instancia guardó una con la versión anterior), se repite con espera creciente. Si se
 * agotan las pasadas, se retoma en el próximo arranque.</li>
 * </ul>
 */
@Service
public class RecalculoService {

    private static final Logger log = LoggerFactory.getLogger(RecalculoService.class);

    /**
     * Resultado de una corrida: {@code recalculadas} suma todas las pasadas, {@code fallidas} es de la
     * última, y {@code completo} indica que la versión quedó publicada para lectura.
     */
    public record Resultado(String version, long pendientes, int recalculadas, int fallidas, boolean completo) {
    }

    private final EvaluacionRepositorio repositorio;
    private final EvaluacionService evaluacion;
    private final RecalculoProperties props;
    /** Pasadas completas por corrida antes de dejarlo para el próximo arranque. */
    static final int PASADAS = 3;

    private final AtomicBoolean enCurso = new AtomicBoolean();
    private volatile boolean detenido;
    private volatile Thread hilo;

    RecalculoService(EvaluacionRepositorio repositorio, EvaluacionService evaluacion, RecalculoProperties props) {
        this.repositorio = repositorio;
        this.evaluacion = evaluacion;
        this.props = props;
    }

    /** En segundo plano: la API atiende mientras tanto y las lecturas siguen con la versión anterior. */
    @EventListener(ApplicationReadyEvent.class)
    void alIniciar() {
        if (!props.alIniciar()) {
            return;
        }
        hilo = Thread.ofVirtual().name("recalculo-notas").start(() -> {
            try {
                recalcular();
            } catch (RuntimeException e) {
                // Se reintenta en el próximo arranque; lo ya recalculado se conserva.
                log.error("Falló el recálculo de Notas: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** Al apagar la API corta entre Partidas, sin esperar a que se cierre el pool de conexiones. */
    @EventListener(ContextClosedEvent.class)
    void alApagar() {
        detenido = true;
        Thread actual = hilo;
        if (actual != null) {
            actual.interrupt();
        }
    }

    /** @return vacío si ya había un recálculo en curso o no hay Fórmula vigente */
    public Optional<Resultado> recalcular() {
        if (!enCurso.compareAndSet(false, true)) {
            log.info("Ya hay un recálculo de Notas en curso");
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(recalcularVigente());
        } finally {
            enCurso.set(false);
        }
    }

    private Resultado recalcularVigente() {
        evaluacion.invalidarFormula();
        Optional<Formula> vigente = repositorio.formulaVigente();
        if (vigente.isEmpty()) {
            log.warn("No hay Fórmula vigente: no se recalcula");
            return null;
        }
        Formula formula = vigente.get();
        short version = formula.versionId();
        boolean publicada = repositorio.versionDeLectura().filter(v -> v == version).isPresent();
        if (publicada && !repositorio.hayPartidasSinEvaluar(version)) {
            return new Resultado(formula.codigo(), 0, 0, 0, true);
        }
        long pendientes = repositorio.contarPartidasSinEvaluar(version);
        log.info("Recálculo de Notas con la Fórmula {}: {} Partidas pendientes", formula.codigo(), pendientes);

        int recalculadas = 0;
        int fallidas = 0;
        boolean completo = false;
        for (int pasada = 1; pasada <= PASADAS && !cortar(); pasada++) {
            fallidas = 0;
            int enLaPasada = 0;
            long ultima = 0;
            while (!cortar()) {
                List<Long> lote = repositorio.partidasSinEvaluar(version, ultima, props.lote());
                if (lote.isEmpty()) {
                    break;
                }
                for (long partidaId : lote) {
                    if (cortar()) {
                        break;
                    }
                    try {
                        evaluacion.evaluarCon(partidaId, formula);
                        recalculadas++;
                    } catch (RuntimeException e) {
                        fallidas++;
                        log.warn("No se pudo recalcular la Partida {}: {}", partidaId, e.getClass().getSimpleName());
                    }
                    ultima = partidaId;
                    enLaPasada++;
                }
                log.info("Recálculo {} (pasada {}): {} Partidas procesadas de {} pendientes al inicio ({} con error)",
                        formula.codigo(), pasada, enLaPasada, pendientes, fallidas);
                pausar(props.pausaEntreLotes());
            }
            if (cortar()) {
                break;
            }
            if (fallidas == 0 && !repositorio.hayPartidasSinEvaluar(version)) {
                completo = true;
                break;
            }
            if (pasada < PASADAS) {
                log.warn("Recálculo {}: quedan Partidas pendientes, se reintenta", formula.codigo());
                pausar(props.pausaEntreLotes().multipliedBy(50L * pasada));
            }
        }

        if (completo) {
            repositorio.marcarRecalculada(formula.versionId());
            evaluacion.invalidarFormula();
            log.info("Recálculo {} terminado: {} Partidas; la lectura pasa a esta versión", formula.codigo(), recalculadas);
        } else {
            log.warn("Recálculo {} incompleto ({} con error): se retoma en el próximo arranque", formula.codigo(), fallidas);
        }
        return new Resultado(formula.codigo(), pendientes, recalculadas, fallidas, completo);
    }

    private boolean cortar() {
        return detenido || Thread.currentThread().isInterrupted();
    }

    private static void pausar(Duration pausa) {
        if (pausa.isZero()) {
            return;
        }
        try {
            Thread.sleep(pausa);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
