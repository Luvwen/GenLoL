package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import com.genlol.api.evaluacion.EvaluacionService;
import com.genlol.api.riot.CuentaRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;
import com.genlol.api.riot.RiotId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/** Errores de la base durante la importación: siempre terminan en Reintentable. */
class ImportacionServiceTest {

    private final RiotClient riot = mock(RiotClient.class);
    private final IngestaRepositorio repositorio = mock(IngestaRepositorio.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final EvaluacionService evaluacion = mock(EvaluacionService.class);
    private ImportacionService servicio;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void preparar() {
        servicio = new ImportacionService(riot, repositorio, evaluacion, mock(com.genlol.api.estilo.RasgosService.class),
                mock(com.genlol.api.benchmark.BenchmarkService.class), tx,
                new IngestaProperties(20, 2, Duration.ofSeconds(1), Duration.ofMinutes(5), Duration.ofMinutes(5),
                        Duration.ofMinutes(1), 10, Duration.ofMinutes(10)));
        when(riot.cuentaPorRiotId(any(), any())).thenReturn(new CuentaRiot("puuid-x", "Equis", "LAS"));
        when(repositorio.perfilPorPuuid("puuid-x")).thenReturn(Optional.empty());
        when(riot.idsDePartidas(eq("puuid-x"), any(), anyInt(), anyInt())).thenReturn(List.of("LA2_1"));
        when(riot.partida(eq("LA2_1"), any())).thenReturn(
                PartidasDePrueba.partida("LA2_1", 420, 1800, PartidasDePrueba.diez("puuid-x", "LA2_1")));
        when(repositorio.partidasGuardadas(any())).thenReturn(Set.of());
        // El TransactionTemplate de prueba ejecuta el callback sin transacción real.
        when(tx.execute(any())).thenAnswer(inv -> ((TransactionCallback<Object>) inv.getArgument(0)).doInTransaction(null));
        doAnswer(inv -> {
            ((Consumer<TransactionStatus>) inv.getArgument(0)).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
    }

    private RiotId id() {
        return RiotId.parsear("Equis#LAS");
    }

    @Test
    void sinConexionALaBaseEsReintentable() {
        doThrow(new CannotCreateTransactionException("sin conexión")).when(tx).execute(any());

        assertThatThrownBy(() -> servicio.importarPrimeraVez(id(), Plataforma.LA2))
                .isInstanceOf(IngestaException.Reintentable.class);
    }

    @Test
    void unErrorTransitorioAlGuardarSeReintentaUnaVez() {
        when(repositorio.guardarPartida(any()))
                .thenThrow(new CannotAcquireLockException("deadlock"))
                .thenReturn(Optional.of(1L));

        var resultado = servicio.importarPrimeraVez(id(), Plataforma.LA2);

        assertThat(resultado.partidasNuevas()).isEqualTo(1);
        verify(repositorio, times(2)).guardarPartida(any());
    }

    @Test
    void dosErroresTransitoriosSeguidosSonReintentables() {
        when(repositorio.guardarPartida(any())).thenThrow(new CannotAcquireLockException("deadlock"));

        assertThatThrownBy(() -> servicio.importarPrimeraVez(id(), Plataforma.LA2))
                .isInstanceOf(IngestaException.Reintentable.class);
        verify(repositorio, times(2)).guardarPartida(any());
        verify(repositorio, never()).marcarActualizado(anyLong(), any());
    }

    @Test
    void unErrorTransitorioAlEvaluarReintentaGuardarYEvaluar() {
        when(repositorio.guardarPartida(any())).thenReturn(Optional.of(1L));
        when(evaluacion.evaluar(1L)).thenThrow(new CannotAcquireLockException("deadlock")).thenReturn(10);

        var resultado = servicio.importarPrimeraVez(id(), Plataforma.LA2);

        assertThat(resultado.partidasNuevas()).isEqualTo(1);
        verify(repositorio, times(2)).guardarPartida(any());
        verify(evaluacion, times(2)).evaluar(1L);
    }

    @Test
    void siLaEvaluacionViolaUnaReglaDeLaBaseLaPartidaSeDescarta() {
        when(repositorio.guardarPartida(any())).thenReturn(Optional.of(1L));
        when(evaluacion.evaluar(1L)).thenThrow(new DataIntegrityViolationException("evaluacion_puesto"));

        var resultado = servicio.importarPrimeraVez(id(), Plataforma.LA2);

        // En una transacción real, el rollback deshace también la Partida guardada.
        assertThat(resultado.partidasNuevas()).isZero();
    }

    @Test
    void guardaElRiotIdCanonicoDeRiot() {
        when(repositorio.guardarPartida(any())).thenReturn(Optional.of(1L));

        servicio.importarPrimeraVez(RiotId.parsear("equis#las"), Plataforma.LA2);

        verify(repositorio).guardarPerfilBuscado(eq("puuid-x"), anyString(), eq("Equis"), eq("LAS"));
    }

    // --- KAN-69: cronología ---------------------------------------------------------------

    private void dosPartidas() {
        when(riot.idsDePartidas(eq("puuid-x"), any(), anyInt(), anyInt())).thenReturn(List.of("LA2_1", "LA2_2"));
        when(riot.partida(eq("LA2_2"), any())).thenReturn(
                PartidasDePrueba.partida("LA2_2", 420, 1800, PartidasDePrueba.diez("puuid-x", "LA2_2")));
        when(repositorio.guardarPartida(any())).thenReturn(Optional.of(1L));
    }

    @Test
    void sinCuotaNoSePidenMasCronologiasYLasPartidasSeGuardanIgual() {
        dosPartidas();
        when(riot.cronologia(any(), any())).thenThrow(new RiotException.NoDisponible("HTTP 429", null));

        assertThat(servicio.importarPrimeraVez(id(), Plataforma.LA2).partidasNuevas()).isEqualTo(2);

        verify(riot, times(1)).cronologia(any(), any());
        verify(repositorio, times(2)).guardarPartida(argThat(p -> p.ordenes().isEmpty()));
    }

    @Test
    void siLaKeySeRechazaEnUnaCronologiaEsaPartidaSeGuardaYLaImportacionQuedaParaReintentar() {
        dosPartidas();
        when(riot.cronologia(any(), any())).thenThrow(new RiotException.ClaveInvalida(403));
        // El cliente real abre el circuito al rechazarse la key: el pedido siguiente falla.
        when(riot.partida(eq("LA2_2"), any())).thenThrow(new RiotException.NoDisponible("circuito abierto", null));

        assertThatThrownBy(() -> servicio.importarPrimeraVez(id(), Plataforma.LA2))
                .isInstanceOf(IngestaException.Reintentable.class);

        verify(repositorio, times(1)).guardarPartida(argThat(p -> p.riotId().equals("LA2_1") && p.ordenes().isEmpty()));
    }

    @Test
    void unaCronologiaIlegibleNoCortaLasDemas() {
        dosPartidas();
        when(riot.cronologia(any(), any())).thenThrow(new RiotException.RespuestaInvalida());

        assertThat(servicio.importarPrimeraVez(id(), Plataforma.LA2).partidasNuevas()).isEqualTo(2);

        verify(riot, times(2)).cronologia(any(), any());
    }

    @Test
    void siUnaPartidaNoTieneCronologiaSeSiguePidiendoLaDeLasDemas() {
        dosPartidas();
        when(riot.cronologia(eq("LA2_1"), any())).thenThrow(new RiotException.NoEncontrado());
        when(riot.cronologia(eq("LA2_2"), any())).thenReturn(PartidasDePrueba.leerCronologia(
                PartidasDePrueba.cronologia("LA2_2", "puuid-x", PartidasDePrueba.EVENTOS)));

        assertThat(servicio.importarPrimeraVez(id(), Plataforma.LA2).partidasNuevas()).isEqualTo(2);

        verify(repositorio).guardarPartida(argThat(p -> p.riotId().equals("LA2_2") && p.ordenes().size() == 10));
    }

    // --- snapshot de rango (KAN-78) ---------------------------------------------------------

    @Test
    void conPartidasNuevasRegistraElRangoUnaSolaVez() {
        when(repositorio.guardarPerfilBuscado(any(), any(), any(), any())).thenReturn(5L);
        dosPartidas();

        assertThat(servicio.importarPrimeraVez(id(), Plataforma.LA2).partidasNuevas()).isEqualTo(2);

        verify(riot, times(1)).rangos("puuid-x", Plataforma.LA2);
    }

    @Test
    void sinPartidasNuevasLaBusquedaSigueConUnaLlamadaYLaDedupeEvitaElDuplicado() {
        when(repositorio.partidasGuardadas(any())).thenReturn(Set.of("LA2_1"));

        assertThat(servicio.importarPrimeraVez(id(), Plataforma.LA2).partidasNuevas()).isZero();

        verify(riot, times(1)).rangos(any(), any());
    }

    @Test
    void siLeagueFallaLaImportacionTerminaBien() {
        dosPartidas();
        when(riot.rangos(any(), any())).thenThrow(new RiotException.NoDisponible("HTTP 503", null));

        assertThat(servicio.importarPrimeraVez(id(), Plataforma.LA2).partidasNuevas()).isEqualTo(2);

        verify(repositorio, never()).registrarRango(anyLong(), any());
    }

    @Test
    void siSeCortaConPartidasGuardadasRegistraElRangoAntesDePropagar() {
        dosPartidas();
        when(riot.partida(eq("LA2_2"), any())).thenThrow(new RiotException.NoDisponible("HTTP 503", null));

        assertThatThrownBy(() -> servicio.importarNuevas(5L, "puuid-x", Plataforma.LA2))
                .isInstanceOf(IngestaException.Reintentable.class);

        verify(riot, times(1)).rangos("puuid-x", Plataforma.LA2);
    }

    @Test
    void siSeCortaSinPartidasGuardadasNoPideElRango() {
        when(riot.partida(eq("LA2_1"), any())).thenThrow(new RiotException.NoDisponible("HTTP 503", null));

        assertThatThrownBy(() -> servicio.importarNuevas(5L, "puuid-x", Plataforma.LA2))
                .isInstanceOf(IngestaException.Reintentable.class);

        verify(riot, never()).rangos(any(), any());
    }
}
