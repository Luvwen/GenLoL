package com.genlol.api.evaluacion;

import static org.assertj.core.api.Assertions.assertThat;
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

    private static final DatosPartida PARTIDA = new DatosPartida(1, true, false, 1800,
            java.util.stream.LongStream.rangeClosed(1, 10).mapToObj(id -> new DatosPartida.Participante(id,
                    (short) (id <= 5 ? 100 : 200), "TOP", false, null, 3, 3, 6, 150, 9000, 15000, 20, 5000)).toList());

    private static final Formula V2 = new Formula((short) 2, "v2", MotorDeEvaluacionTest.V1.pesosPorRol());

    @Test
    void duranteUnRecalculoEvaluaTambienConLaVersionDeLectura() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(V2));
        when(repositorio.formulaDeLectura()).thenReturn(Optional.of(MotorDeEvaluacionTest.V1));
        when(repositorio.datosDePartida(1)).thenReturn(Optional.of(PARTIDA));

        assertThat(servicio.evaluar(1)).isEqualTo(10);

        verify(repositorio).guardar(org.mockito.ArgumentMatchers.eq((short) 2), org.mockito.ArgumentMatchers.anyList());
        verify(repositorio).guardar(org.mockito.ArgumentMatchers.eq(MotorDeEvaluacionTest.V1.versionId()),
                org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void sinRecalculoEnCursoEvaluaUnaSolaVez() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(MotorDeEvaluacionTest.V1));
        when(repositorio.formulaDeLectura()).thenReturn(Optional.of(MotorDeEvaluacionTest.V1));
        when(repositorio.datosDePartida(1)).thenReturn(Optional.of(PARTIDA));

        servicio.evaluar(1);

        verify(repositorio, times(1)).guardar(org.mockito.ArgumentMatchers.anyShort(), org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void sinFormulaVigenteNoCacheaElVacio() {
        when(repositorio.formulaVigente()).thenReturn(Optional.empty());

        servicio.evaluar(1);
        servicio.evaluar(2);

        verify(repositorio, times(2)).formulaVigente();
    }
}
