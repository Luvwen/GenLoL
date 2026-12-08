package com.genlol.api.lectura;

import com.genlol.api.estilo.RasgosDeEstilo;
import com.genlol.api.estilo.RasgosService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * Detalle de una Partida con los rasgos de estilo de cada Participante (KAN-31). Lee la Partida y
 * los rasgos en dos pasos separados: si los rasgos fallan (p. ej. el timeout de 2 s), el detalle
 * igual sale con Nota, Puesto y Desglose, y los rasgos en {@code SIN_DATOS}.
 */
@Service
class DetallePartidaService {

    private static final Logger log = LoggerFactory.getLogger(DetallePartidaService.class);

    private final LecturaRepositorio repositorio;
    private final RasgosService rasgos;

    DetallePartidaService(LecturaRepositorio repositorio, RasgosService rasgos) {
        this.repositorio = repositorio;
        this.rasgos = rasgos;
    }

    Optional<Respuestas.Partida> partida(String riotId) {
        return repositorio.partida(riotId).map(this::conRasgos);
    }

    private Respuestas.Partida conRasgos(LecturaRepositorio.PartidaLeida leida) {
        Map<Long, RasgosDeEstilo> estilo = rasgosDe(leida.id());
        List<Respuestas.Participante> participantes = new ArrayList<>();
        for (int i = 0; i < leida.participantes().size(); i++) {
            RasgosDeEstilo r = estilo.getOrDefault(leida.participantes().get(i), RasgosDeEstilo.NINGUNO);
            participantes.add(leida.partida().participantes().get(i).conRasgos(MapeoRasgos.aContrato(r)));
        }
        return leida.partida().conParticipantes(List.copyOf(participantes));
    }

    private Map<Long, RasgosDeEstilo> rasgosDe(long partidaId) {
        try {
            return rasgos.dePartida(partidaId);
        } catch (DataAccessException e) {
            // Sin PII: solo el tipo de error. Los rasgos son descriptivos; el detalle no depende de ellos.
            log.warn("Rasgos de estilo no disponibles para el detalle: {}", e.getClass().getSimpleName());
            return Map.of();
        }
    }
}
