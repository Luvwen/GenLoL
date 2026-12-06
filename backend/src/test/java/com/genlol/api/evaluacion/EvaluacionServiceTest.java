package com.genlol.api.evaluacion;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class EvaluacionServiceTest {

    private static final class Reloj extends Clock {
        Instant ahora = Instant.parse("2026-12-06T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }

    private final EvaluacionRepositorio repositorio = mock(EvaluacionRepositorio.class);
    private final Reloj reloj = new Reloj();
    private final EvaluacionService servicio = new EvaluacionService(repositorio, reloj);

    @Test
    void laFormulaSeReleeRecienPasadoElMinutoOAlInvalidar() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(MotorDeEvaluacionTest.V1));
        when(repositorio.datosDePartida(anyLong())).thenReturn(Optional.empty());

        servicio.evaluar(1);
        reloj.ahora = reloj.ahora.plusSeconds(59);
        servicio.evaluar(2);
        verify(repositorio, times(1)).formulaVigente();

        reloj.ahora = reloj.ahora.plusSeconds(2);
        servicio.evaluar(3);
        verify(repositorio, times(2)).formulaVigente();

        servicio.invalidarFormula();
        servicio.evaluar(4);
        verify(repositorio, times(3)).formulaVigente();
    }

    @Test
    void sinFormulaVigenteNoCacheaElVacio() {
        when(repositorio.formulaVigente()).thenReturn(Optional.empty());

        servicio.evaluar(1);
        servicio.evaluar(2);

        verify(repositorio, times(2)).formulaVigente();
    }
}
