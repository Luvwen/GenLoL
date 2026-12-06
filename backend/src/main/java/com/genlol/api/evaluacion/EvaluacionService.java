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
    private volatile Optional<Formula> formula = Optional.empty();
    private volatile Instant leidaEn = Instant.MIN;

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

    private Optional<Formula> formulaVigente() {
        Instant ahora = reloj.instant();
        if (formula.isEmpty() || ahora.isAfter(leidaEn.plus(VIGENCIA_CACHE))) {
            formula = repositorio.formulaVigente();
            leidaEn = ahora;
        }
        return formula;
    }
}
