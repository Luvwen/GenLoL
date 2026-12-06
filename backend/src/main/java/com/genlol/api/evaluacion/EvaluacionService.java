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
 * Calcula y guarda la Nota y el Puesto de una Partida con la Fórmula vigente. Se suma a la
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
    private record Cache(Optional<Formula> formula, Instant leidaEn) {
    }

    private volatile Cache cache = new Cache(Optional.empty(), Instant.MIN);

    @Autowired
    EvaluacionService(EvaluacionRepositorio repositorio) {
        this(repositorio, Clock.systemUTC());
    }

    EvaluacionService(EvaluacionRepositorio repositorio, Clock reloj) {
        this.repositorio = repositorio;
        this.reloj = reloj;
    }

    /** @return cuántos Participantes se evaluaron (0 si la Partida no lleva Nota) */
    @Transactional
    public int evaluar(long partidaId) {
        var vigente = formulaVigente();
        if (vigente.isEmpty()) {
            log.warn("No hay Fórmula vigente: la Partida {} queda sin evaluar", partidaId);
            return 0;
        }
        var datos = repositorio.datosDePartida(partidaId);
        if (datos.isEmpty()) {
            return 0;
        }
        List<MotorDeEvaluacion.Evaluacion> evaluaciones = MotorDeEvaluacion.evaluar(datos.get(), vigente.get());
        repositorio.guardar(vigente.get().versionId(), evaluaciones);
        return evaluaciones.size();
    }

    /** Olvida la Fórmula cacheada; lo usa quien cambia la versión vigente en caliente (KAN-19). */
    public void invalidarFormula() {
        cache = new Cache(Optional.empty(), Instant.MIN);
    }

    private Optional<Formula> formulaVigente() {
        Cache actual = cache;
        Instant ahora = reloj.instant();
        if (actual.formula().isEmpty() || ahora.isAfter(actual.leidaEn().plus(VIGENCIA_CACHE))) {
            actual = new Cache(repositorio.formulaVigente(), ahora);
            cache = actual;
        }
        return actual.formula();
    }
}
