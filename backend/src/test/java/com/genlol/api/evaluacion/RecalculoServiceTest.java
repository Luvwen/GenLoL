package com.genlol.api.evaluacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

class RecalculoServiceTest {

    private static final Formula V2 = new Formula((short) 2, "v2", MotorDeEvaluacionTest.V1.pesosPorRol(), Curva.SUAVE);

    private final EvaluacionRepositorio repositorio = mock(EvaluacionRepositorio.class);
    private final EvaluacionService evaluacion = mock(EvaluacionService.class);
    private final RecalculoService recalculo = new RecalculoService(repositorio, evaluacion,
            new RecalculoProperties(false, 2, Duration.ZERO));

    private void conV2Pendiente(long pendientes) {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(V2));
        when(repositorio.versionDeLectura()).thenReturn(Optional.of((short) 1));
        when(repositorio.contarPartidasSinEvaluar((short) 2)).thenReturn(pendientes);
    }

    @Test
    void recorreLasPendientesPorLotesYPublicaLaVersion() {
        conV2Pendiente(3);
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
    void unFalloPasajeroSeReintentaEnLaMismaCorridaYPublica() {
        conV2Pendiente(2);
        // Primera pasada: la 10 falla. Segunda pasada: solo queda la 10 y sale bien.
        when(repositorio.partidasSinEvaluar((short) 2, 0, 2)).thenReturn(List.of(10L, 11L), List.of(10L));
        when(repositorio.partidasSinEvaluar((short) 2, 11, 2)).thenReturn(List.of());
        when(repositorio.partidasSinEvaluar((short) 2, 10, 2)).thenReturn(List.of());
        when(evaluacion.evaluarCon(10, V2)).thenThrow(new QueryTimeoutException("lenta")).thenReturn(10);

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado).isEqualTo(new RecalculoService.Resultado("v2", 2, 2, 0, true));
        verify(evaluacion, times(2)).evaluarCon(10, V2);
        verify(repositorio).marcarRecalculada((short) 2);
    }

    @Test
    void siQuedanPendientesSinErrorTambienRepitePasada() {
        conV2Pendiente(1);
        // Otra instancia guardó una Partida con la versión anterior después de la primera pasada.
        when(repositorio.partidasSinEvaluar((short) 2, 0, 2)).thenReturn(List.of(10L), List.of(20L));
        when(repositorio.partidasSinEvaluar((short) 2, 10, 2)).thenReturn(List.of());
        when(repositorio.partidasSinEvaluar((short) 2, 20, 2)).thenReturn(List.of());
        when(repositorio.hayPartidasSinEvaluar((short) 2)).thenReturn(true, false);

        assertThat(recalculo.recalcular().orElseThrow().completo()).isTrue();

        verify(evaluacion).evaluarCon(20, V2);
    }

    @Test
    void unaPartidaQueFallaSiempreAgotaLasPasadasYNoPublica() {
        conV2Pendiente(2);
        when(repositorio.partidasSinEvaluar((short) 2, 0, 2)).thenReturn(List.of(10L, 11L), List.of(10L));
        when(repositorio.partidasSinEvaluar((short) 2, 11, 2)).thenReturn(List.of());
        when(repositorio.partidasSinEvaluar((short) 2, 10, 2)).thenReturn(List.of());
        doThrow(new QueryTimeoutException("lenta")).when(evaluacion).evaluarCon(10, V2);

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado.fallidas()).isEqualTo(1);
        assertThat(resultado.completo()).isFalse();
        verify(evaluacion, times(RecalculoService.PASADAS)).evaluarCon(10, V2);
        verify(evaluacion).evaluarCon(11, V2);
        verify(repositorio, never()).marcarRecalculada(anyShort());
    }

    @Test
    void alApagarCortaSinPublicar() {
        conV2Pendiente(4);
        when(repositorio.partidasSinEvaluar((short) 2, 0, 2)).thenReturn(List.of(10L, 11L));
        when(evaluacion.evaluarCon(10, V2)).thenAnswer(i -> {
            recalculo.alApagar();
            return 10;
        });

        var resultado = recalculo.recalcular().orElseThrow();

        assertThat(resultado.completo()).isFalse();
        verify(evaluacion, never()).evaluarCon(11, V2);
        verify(repositorio, never()).marcarRecalculada(anyShort());
    }

    @Test
    void sinPendientesYConLaVersionYaPublicadaNoHaceNada() {
        when(repositorio.formulaVigente()).thenReturn(Optional.of(V2));
        when(repositorio.versionDeLectura()).thenReturn(Optional.of((short) 2));

        assertThat(recalculo.recalcular()).contains(new RecalculoService.Resultado("v2", 0, 0, 0, true));

        verify(repositorio, never()).contarPartidasSinEvaluar(anyShort());
        verify(repositorio, never()).partidasSinEvaluar(anyShort(), anyLong(), eq(2));
        verify(repositorio, never()).marcarRecalculada(anyShort());
    }

    @Test
    void sinPendientesPeroSinPublicarLaPublica() {
        conV2Pendiente(0);

        assertThat(recalculo.recalcular().orElseThrow().completo()).isTrue();

        verify(repositorio).marcarRecalculada((short) 2);
    }

    @Test
    void sinFormulaVigenteNoRecalcula() {
        assertThat(recalculo.recalcular()).isEmpty();

        verify(repositorio, never()).contarPartidasSinEvaluar(anyShort());
    }
}
