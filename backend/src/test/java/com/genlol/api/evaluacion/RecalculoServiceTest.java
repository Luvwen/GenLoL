package com.genlol.api.evaluacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

class RecalculoServiceTest {

    private static final Formula V2 = new Formula((short) 2, "v2", MotorDeEvaluacionTest.V1.pesosPorRol());

    private final EvaluacionRepositorio repositorio = mock(EvaluacionRepositorio.class);
    private final EvaluacionService evaluacion = mock(EvaluacionService.class);
    private final RecalculoService recalculo = new RecalculoService(repositorio, evaluacion,
            new RecalculoProperties(false, 2, Duration.ZERO));

    @Test
    void recorreLasPendientesPorLotesYPublicaLaVersion() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(V2));
        when(repositorio.versionDeLectura()).thenReturn(Optional.of((short) 1));
        when(repositorio.contarPartidasSinEvaluar((short) 2)).thenReturn(3L, 0L);
        when(repositorio.partidasSinEvaluar((short) 2, 0, 2)).thenReturn(List.of(10L, 11L));
        when(repositorio.partidasSinEvaluar((short) 2, 11, 2)).thenReturn(List.of(15L));
        when(repositorio.partidasSinEvaluar((short) 2, 15, 2)).thenReturn(List.of());

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado).isEqualTo(new RecalculoService.Resultado("v2", 3, 3, 0, true));
        verify(evaluacion).evaluarCon(10, V2);
        verify(evaluacion).evaluarCon(15, V2);
        verify(repositorio).marcarRecalculada((short) 2);
    }

    @Test
    void unaPartidaQueFallaNoFrenaALasDemasPeroNoPublica() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(V2));
        when(repositorio.contarPartidasSinEvaluar((short) 2)).thenReturn(2L);
        when(repositorio.partidasSinEvaluar((short) 2, 0, 2)).thenReturn(List.of(10L, 11L));
        when(repositorio.partidasSinEvaluar((short) 2, 11, 2)).thenReturn(List.of());
        doThrow(new QueryTimeoutException("lenta")).when(evaluacion).evaluarCon(10, V2);

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado.recalculadas()).isEqualTo(1);
        assertThat(resultado.fallidas()).isEqualTo(1);
        assertThat(resultado.completo()).isFalse();
        verify(evaluacion).evaluarCon(11, V2);
        verify(repositorio, never()).marcarRecalculada(anyShort());
    }

    @Test
    void sinPendientesYConLaVersionYaPublicadaNoHaceNada() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(V2));
        when(repositorio.versionDeLectura()).thenReturn(Optional.of((short) 2));

        assertThat(recalculo.recalcular()).contains(new RecalculoService.Resultado("v2", 0, 0, 0, true));

        verify(repositorio, never()).partidasSinEvaluar(anyShort(), anyLong(), eq(2));
        verify(repositorio, never()).marcarRecalculada(anyShort());
    }

    @Test
    void sinPendientesPeroSinPublicarLaPublica() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(V2));
        when(repositorio.versionDeLectura()).thenReturn(Optional.of((short) 1));

        assertThat(recalculo.recalcular().orElseThrow().completo()).isTrue();

        verify(repositorio).marcarRecalculada((short) 2);
    }

    @Test
    void sinFormulaVigenteNoRecalcula() {
        assertThat(recalculo.recalcular()).isEmpty();

        verify(repositorio, never()).contarPartidasSinEvaluar(anyShort());
    }
}
