package com.genlol.api.evaluacion;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Calcula y guarda la Nota y el Puesto de una Partida con la Fórmula vigente. Corre dentro de la
 * transacción de quien la llama: la ingesta evalúa cada Partida en la misma transacción en que la
 * guarda, así no hay Partidas evaluables sin Evaluación.
 */
@Service
public class EvaluacionService {

    private static final Logger log = LoggerFactory.getLogger(EvaluacionService.class);

    private final EvaluacionRepositorio repositorio;

    EvaluacionService(EvaluacionRepositorio repositorio) {
        this.repositorio = repositorio;
    }

    /** @return cuántos Participantes se evaluaron (0 si la Partida no lleva Nota) */
    public int evaluar(long partidaId) {
        var formula = repositorio.formulaVigente();
        if (formula.isEmpty()) {
            log.warn("No hay Fórmula vigente: la Partida {} queda sin evaluar", partidaId);
            return 0;
        }
        var datos = repositorio.datosDePartida(partidaId);
        if (datos.isEmpty()) {
            return 0;
        }
        List<MotorDeEvaluacion.Evaluacion> evaluaciones = MotorDeEvaluacion.evaluar(datos.get(), formula.get());
        repositorio.guardar(formula.get().versionId(), evaluaciones);
        return evaluaciones.size();
    }
}
