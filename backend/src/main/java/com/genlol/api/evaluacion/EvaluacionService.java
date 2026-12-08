package com.genlol.api.evaluacion;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Calcula y guarda la Nota, el Puesto y el Desglose de una Partida con la Fórmula vigente. Se suma a la
 * transacción de quien la llama (la ingesta evalúa cada Partida en la misma transacción en que la
 * guarda); llamada sola, abre la suya, así una falla nunca deja Puestos a medias.
 */
@Service
public class EvaluacionService {

    private static final Logger log = LoggerFactory.getLogger(EvaluacionService.class);
    /** La Fórmula vigente cambia muy rara vez (migración o recálculo): basta releerla cada minuto. */
    private static final Duration VIGENCIA_CACHE = Duration.ofMinutes(1);

    private final EvaluacionRepositorio repositorio;
    private final Clock reloj;
    private record Cache(Optional<Formula> vigente, Optional<Formula> lectura, Instant leidaEn) {
    }

    private volatile Cache cache = new Cache(Optional.empty(), Optional.empty(), Instant.MIN);

    @Autowired
    EvaluacionService(EvaluacionRepositorio repositorio) {
        this(repositorio, Clock.systemUTC());
    }

    EvaluacionService(EvaluacionRepositorio repositorio, Clock reloj) {
        this.repositorio = repositorio;
        this.reloj = reloj;
    }

    /**
     * Evalúa con la Fórmula vigente. Durante un recálculo (KAN-19) también con la versión de
     * lectura, así una Partida nueva se ve igual que las demás hasta que el recálculo termine.
     *
     * @return cuántos Participantes se evaluaron con la vigente (0 si la Partida no lleva Nota)
     */
    @Transactional
    public int evaluar(long partidaId) {
        Cache formulas = formulas();
        if (formulas.vigente().isEmpty()) {
            log.warn("No hay Fórmula vigente: la Partida {} queda sin evaluar", partidaId);
            return 0;
        }
        var datos = repositorio.datosDePartida(partidaId);
        if (datos.isEmpty()) {
            return 0;
        }
        Formula vigente = formulas.vigente().get();
        int evaluados = guardar(datos.get(), vigente);
        formulas.lectura().filter(l -> l.versionId() != vigente.versionId()).ifPresent(l -> guardar(datos.get(), l));
        return evaluados;
    }

    /** Evalúa con una Fórmula dada, en su propia transacción si no hay una en curso (recálculo). */
    @Transactional
    public int evaluarCon(long partidaId, Formula formula) {
        return repositorio.datosDePartida(partidaId).map(d -> guardar(d, formula)).orElse(0);
    }

    /** Olvida las Fórmulas cacheadas; lo usa el recálculo al cambiar la versión de lectura (KAN-19). */
    public void invalidarFormula() {
        cache = new Cache(Optional.empty(), Optional.empty(), Instant.MIN);
    }

    private int guardar(DatosPartida datos, Formula formula) {
        List<MotorDeEvaluacion.Evaluacion> evaluaciones = MotorDeEvaluacion.evaluar(datos, formula);
        repositorio.guardar(formula.versionId(), evaluaciones);
        return evaluaciones.size();
    }

    private Cache formulas() {
        Cache actual = cache;
        Instant ahora = reloj.instant();
        if (actual.vigente().isEmpty() || ahora.isAfter(actual.leidaEn().plus(VIGENCIA_CACHE))) {
            actual = new Cache(repositorio.formulaVigente(), repositorio.formulaDeLectura(), ahora);
            cache = actual;
        }
        return actual;
    }
}
