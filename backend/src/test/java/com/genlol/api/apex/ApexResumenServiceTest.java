package com.genlol.api.apex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;

import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ApexResumenServiceTest {

    private static final Instant AHORA = Instant.parse("2026-12-16T12:00:00Z");
    private static final Duration TTL = Duration.ofDays(3);
    private static final Duration LEASE = Duration.ofMinutes(1);
    private static final Plataforma LA2 = Plataforma.LA2;

    private final RiotClient riot = mock(RiotClient.class);
    private final ApexRepositorio repositorio = mock(ApexRepositorio.class);
    private final Clock reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
    private final List<Runnable> pendientes = new ArrayList<>();
    private final Executor manual = pendientes::add;

    private ApexResumenService servicio(boolean habilitado) {
        return new ApexResumenService(riot, repositorio, reloj, habilitado, TTL, LEASE, 10, 5, manual);
    }

    private void correrPendientes() {
        List<Runnable> copia = new ArrayList<>(pendientes);
        pendientes.clear();
        copia.forEach(Runnable::run);
    }

    private static PartidaRiot partida(String puuid, int cola, String rol, int campeon) {
        var yo = new PartidaRiot.Participante(puuid, "n", "t", 100, rol, campeon, true, false, 1800, 1, 1, 1, 1, 1, 1, 1,
                1, 1, 1, 1, 1);
        var otro = new PartidaRiot.Participante("otro", "n", "t", 200, "TOP", 99, false, false, 1800, 1, 1, 1, 1, 1, 1, 1,
                1, 1, 1, 1, 1);
        return new PartidaRiot(new PartidaRiot.Metadata("LA2_1", List.of(puuid, "otro")),
                new PartidaRiot.Info("LA2", cola, 1_000L, 1800, "26.1", List.of(otro, yo)));
    }

    private void ids(String puuid, Plataforma region, String... ids) {
        when(riot.idsDePartidasRankedSiHayCupo(puuid, region, 10)).thenReturn(Optional.of(List.of(ids)));
    }

    private void partidas(Plataforma region, String puuid, int cantidad, String rol, int campeon) {
        for (int i = 1; i <= cantidad; i++) {
            when(riot.partidaSiHayCupo("LA2_" + i, region)).thenReturn(Optional.of(partida(puuid, 420, rol, campeon)));
        }
    }

    private static String[] idsDe(int n) {
        String[] ids = new String[n];
        for (int i = 0; i < n; i++) {
            ids[i] = "LA2_" + (i + 1);
        }
        return ids;
    }

    @Test
    void procesaUnSoloJugadorPorCicloYGuardaElResumen() {
        when(repositorio.tomarCicloResumen(any(), eq(LEASE))).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        ids("p1", LA2, idsDe(10));
        partidas(LA2, "p1", 10, "TOP", 7);

        ApexResumenService servicio = servicio(true);
        servicio.calcularSiCorresponde();
        correrPendientes();

        ArgumentCaptor<ResumenApex> resumen = ArgumentCaptor.forClass(ResumenApex.class);
        verify(repositorio, times(1)).guardarResumen(eq("p1"), resumen.capture(), eq(AHORA));
        assertThat(resumen.getValue()).isEqualTo(new ResumenApex(List.of("TOP"), List.of(7), 10));
        verify(riot, times(1)).idsDePartidasRankedSiHayCupo(anyString(), any(), anyInt());
        verify(riot, times(10)).partidaSiHayCupo(anyString(), any());
        verify(repositorio, times(1)).siguienteParaResumen(anyString(), any(), any());
        verify(repositorio, never()).registrarFallaResumen(anyString(), any());
    }

    @Test
    void sinCupoParaUnDetalleCortaSinFallaYNoGuardaNada() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        ids("p1", LA2, idsDe(10));
        partidas(LA2, "p1", 3, "TOP", 7);
        when(riot.partidaSiHayCupo("LA2_4", LA2)).thenReturn(Optional.empty());

        ApexResumenService servicio = servicio(true);
        servicio.calcularSiCorresponde();
        correrPendientes();

        verify(repositorio, never()).guardarResumen(anyString(), any(), any());
        verify(repositorio, never()).registrarFallaResumen(anyString(), any());
        verify(riot, never()).partidaSiHayCupo("LA2_5", LA2);
        verify(repositorio, never()).guardarTurnoResumen(anyInt());     // el mismo jugador se retoma en el próximo ciclo
    }

    @Test
    void sinCupoParaLosIdsOUn429OElCircuitoAbiertoCortanSinFalla() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        when(riot.idsDePartidasRankedSiHayCupo("p1", LA2, 10)).thenReturn(Optional.empty());
        servicio(true).calcularSiCorresponde();
        correrPendientes();

        when(riot.idsDePartidasRankedSiHayCupo("p1", LA2, 10))
                .thenThrow(new RiotException.NoDisponible("HTTP 429", null, true));
        servicio(true).calcularSiCorresponde();
        correrPendientes();

        verify(repositorio, never()).guardarResumen(anyString(), any(), any());
        verify(repositorio, never()).registrarFallaResumen(anyString(), any());
    }

    @Test
    void unNoEncontradoOUn5xxSumanFallaConBackoffYNoGuardanResumen() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        when(riot.idsDePartidasRankedSiHayCupo("p1", LA2, 10)).thenThrow(new RiotException.NoEncontrado());
        servicio(true).calcularSiCorresponde();
        correrPendientes();
        verify(repositorio, times(1)).registrarFallaResumen("p1", AHORA);

        reset(riot);
        when(riot.idsDePartidasRankedSiHayCupo("p1", LA2, 10))
                .thenThrow(new RiotException.NoDisponible("HTTP 503", null, false));
        servicio(true).calcularSiCorresponde();
        correrPendientes();
        verify(repositorio, times(2)).registrarFallaResumen("p1", AHORA);

        reset(riot);
        when(riot.idsDePartidasRankedSiHayCupo("p1", LA2, 10)).thenReturn(Optional.of(List.of("LA2_1")));
        when(riot.partidaSiHayCupo("LA2_1", LA2)).thenThrow(new RiotException.RespuestaInvalida());
        servicio(true).calcularSiCorresponde();
        correrPendientes();
        verify(repositorio, times(3)).registrarFallaResumen("p1", AHORA);
        verify(repositorio, never()).guardarResumen(anyString(), any(), any());
    }

    @Test
    void unLeaseVigenteBloqueaElCicloSinLlamarAlRepositorioNiARiot() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.empty());

        servicio(true).calcularSiCorresponde();

        assertThat(pendientes).isEmpty();
        verify(repositorio, never()).siguienteParaResumen(anyString(), any(), any());
        verifyNoInteractions(riot);
    }

    @Test
    void conElInterruptorApagadoNoTomaElLeaseNiLlamaARiot() {
        servicio(false).calcularSiCorresponde();

        assertThat(pendientes).isEmpty();
        verifyNoInteractions(riot, repositorio);
    }

    @Test
    void respetaElTurnoDeRegionesYPasaALaSiguienteSiNoHayPendientes() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(2));        // empieza NA1
        when(repositorio.siguienteParaResumen("na1", AHORA, TTL)).thenReturn(Optional.empty());
        when(repositorio.siguienteParaResumen("br1", AHORA, TTL)).thenReturn(Optional.of("pBr"));
        when(riot.idsDePartidasRankedSiHayCupo("pBr", Plataforma.BR1, 10)).thenReturn(Optional.of(List.of()));

        servicio(true).calcularSiCorresponde();
        correrPendientes();

        verify(repositorio).guardarTurnoResumen(0);           // después de BR1 vuelve a LA2
        verify(repositorio, never()).siguienteParaResumen(eq("la2"), any(), any());
        // Sin partidas ranked: queda guardado el intento insuficiente.
        verify(repositorio).guardarResumen("pBr", new ResumenApex(List.of(), List.of(), 0), AHORA);
        verify(riot, never()).partidaSiHayCupo(anyString(), any());
    }

    @Test
    void sinPendientesEnNingunaRegionNoLlamaARiotNiMueveElTurno() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen(anyString(), any(), any())).thenReturn(Optional.empty());

        servicio(true).calcularSiCorresponde();
        correrPendientes();

        verify(repositorio, times(4)).siguienteParaResumen(anyString(), any(), any());
        verify(repositorio, never()).guardarTurnoResumen(anyInt());
        verifyNoInteractions(riot);
    }

    private ApexResumenService conReceptor(ReceptorDePartidas receptor) {
        return new ApexResumenService(riot, repositorio, reloj, true, TTL, LEASE, 10, 5, manual, receptor);
    }

    @Test
    void entregaLosDetallesDespuesDeGuardarElResumen() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        ids("p1", LA2, "LA2_1", "LA2_2");
        partidas(LA2, "p1", 2, "TOP", 7);
        ReceptorDePartidas receptor = mock(ReceptorDePartidas.class);

        conReceptor(receptor).calcularSiCorresponde();
        correrPendientes();

        var orden = inOrder(riot, repositorio, receptor);
        orden.verify(riot).idsDePartidasRankedSiHayCupo("p1", LA2, 10);
        orden.verify(riot).partidaSiHayCupo("LA2_1", LA2);
        orden.verify(riot).partidaSiHayCupo("LA2_2", LA2);
        orden.verify(repositorio).guardarResumen(eq("p1"), any(), eq(AHORA));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ReceptorDePartidas.Descargada>> entregadas = ArgumentCaptor.forClass(List.class);
        orden.verify(receptor).recibir(eq(LA2), entregadas.capture(), eq(true));
        assertThat(entregadas.getValue()).extracting(ReceptorDePartidas.Descargada::id).containsExactly("LA2_1", "LA2_2");
    }

    @Test
    void conElCicloCortadoAMitadEntregaLoDescargadoYElResumenSigueSinGuardarse() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        ids("p1", LA2, idsDe(10));
        partidas(LA2, "p1", 3, "TOP", 7);
        ReceptorDePartidas receptor = mock(ReceptorDePartidas.class);
        when(riot.partidaSiHayCupo("LA2_4", LA2)).thenReturn(Optional.empty());

        conReceptor(receptor).calcularSiCorresponde();
        correrPendientes();
        when(riot.partidaSiHayCupo("LA2_4", LA2)).thenThrow(new RiotException.NoDisponible("HTTP 429", null, true));
        conReceptor(receptor).calcularSiCorresponde();
        correrPendientes();

        verify(receptor, times(2)).recibir(eq(LA2), org.mockito.ArgumentMatchers.argThat(l -> l.size() == 3), eq(false));
        verify(repositorio, never()).guardarResumen(anyString(), any(), any());
        verify(repositorio, never()).registrarFallaResumen(anyString(), any());
        verify(repositorio, never()).guardarTurnoResumen(anyInt());
    }

    @Test
    void conUnaFallaDelJugadorEntregaLoDescargadoComoIncompletoYSumaLaFallaIgual() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        ids("p1", LA2, "LA2_1", "LA2_2", "LA2_3");
        partidas(LA2, "p1", 2, "TOP", 7);
        when(riot.partidaSiHayCupo("LA2_3", LA2)).thenThrow(new RiotException.NoEncontrado());
        ReceptorDePartidas receptor = mock(ReceptorDePartidas.class);

        conReceptor(receptor).calcularSiCorresponde();
        correrPendientes();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ReceptorDePartidas.Descargada>> entregadas = ArgumentCaptor.forClass(List.class);
        var orden = inOrder(repositorio, receptor);
        orden.verify(repositorio).registrarFallaResumen("p1", AHORA);
        orden.verify(receptor).recibir(eq(LA2), entregadas.capture(), eq(false));
        assertThat(entregadas.getValue()).extracting(ReceptorDePartidas.Descargada::id).containsExactly("LA2_1", "LA2_2");
        verify(repositorio, never()).guardarResumen(anyString(), any(), any());
    }

    @Test
    void unaExcepcionDelReceptorNoCambiaElResultadoNiSumaFalla() {
        when(repositorio.tomarCicloResumen(any(), any())).thenReturn(Optional.of(0));
        when(repositorio.siguienteParaResumen("la2", AHORA, TTL)).thenReturn(Optional.of("p1"));
        ids("p1", LA2, "LA2_1");
        partidas(LA2, "p1", 1, "TOP", 7);
        ApexResumenService servicio = conReceptor((region, descargadas, completo) -> {
            throw new IllegalStateException("base");
        });

        servicio.calcularSiCorresponde();
        correrPendientes();

        verify(repositorio).guardarResumen(eq("p1"), any(), eq(AHORA));
        verify(repositorio).guardarTurnoResumen(1);
        verify(repositorio, never()).registrarFallaResumen(anyString(), any());
    }
}
