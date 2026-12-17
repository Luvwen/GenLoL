package com.genlol.api.apex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

/** El leaderboard (KAN-91) sobre un repositorio simulado. */
class LeaderboardServiceTest {

    private static final Instant AHORA = Instant.parse("2026-12-16T12:00:00Z");
    private static final Duration TTL = Duration.ofHours(1);
    private static final Duration LEASE = Duration.ofMinutes(5);

    private final ApexRepositorio repositorio = mock(ApexRepositorio.class);
    private final ApexEnriquecimientoService enriquecimiento = mock(ApexEnriquecimientoService.class);
    private final ApexSnapshotService servicio = new ApexSnapshotService(mock(RiotClient.class), repositorio,
            TransactionOperations.withoutTransaction(), Clock.fixed(AHORA, ZoneOffset.UTC), TTL, LEASE,
            Runnable::run, enriquecimiento);

    private static EntradaApex entrada(int lp) {
        return new EntradaApex("MASTER", lp, null, 10, 5, false, false, false, false);
    }

    private void estadosDisponibles(Instant actualizado) {
        when(repositorio.estados(any())).thenReturn(Map.of(
                ColaApex.SOLO, new EstadoColaApex(EstadoApex.DISPONIBLE, actualizado),
                ColaApex.FLEX, new EstadoColaApex(EstadoApex.DISPONIBLE, actualizado)));
    }

    @Test
    void laPaginaTiene100FilasConRankDesdeElInicioYRefrescaAmbasColas() {
        estadosDisponibles(AHORA);
        List<FilaLeaderboard> filas = new ArrayList<>();
        for (int i = 0; i < ApexSnapshotService.TAMANO_LEADERBOARD; i++) {
            filas.add(new FilaLeaderboard("la2", entrada(500 - i), null, null, null, null));
        }
        when(repositorio.totalLeaderboard(eq(ColaApex.FLEX), anyCollection(), eq(FiltroLeaderboard.SIN_FILTRO))).thenReturn(450);
        when(repositorio.paginaLeaderboard(eq(ColaApex.FLEX), anyCollection(), eq(FiltroLeaderboard.SIN_FILTRO), eq(200),
                eq(100))).thenReturn(filas);

        LeaderboardApex pagina = servicio.leaderboard(ColaApex.FLEX, Optional.of(Plataforma.LA2), 2);

        assertThat(pagina.total()).isEqualTo(450);
        assertThat(pagina.jugadores()).hasSize(100);
        assertThat(pagina.jugadores().get(0).rank()).isEqualTo(201);
        assertThat(pagina.jugadores().get(99).rank()).isEqualTo(300);
        for (ColaApex cola : ColaApex.values()) {
            verify(repositorio).tomarRefresco(eq("la2"), eq(cola.colaId()), any(), eq(TTL), eq(LEASE));
            verify(enriquecimiento).enriquecerSiCorresponde(Plataforma.LA2, cola);
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void sinRegionIncluyeLasCuatroYConRegionSoloEsa() {
        estadosDisponibles(AHORA);
        ArgumentCaptor<Collection<String>> regiones = ArgumentCaptor.forClass(Collection.class);

        servicio.leaderboard(ColaApex.SOLO, Optional.empty(), 0);
        verify(repositorio).totalLeaderboard(eq(ColaApex.SOLO), regiones.capture(), eq(FiltroLeaderboard.SIN_FILTRO));
        assertThat(regiones.getValue()).containsExactlyInAnyOrder("la2", "la1", "na1", "br1");

        ApexRepositorio otro = mock(ApexRepositorio.class);
        when(otro.estados(any())).thenReturn(Map.of());
        var uno = new ApexSnapshotService(mock(RiotClient.class), otro, TransactionOperations.withoutTransaction(),
                Clock.fixed(AHORA, ZoneOffset.UTC), TTL, LEASE, Runnable::run);
        uno.leaderboard(ColaApex.SOLO, Optional.of(Plataforma.NA1), 0);
        verify(otro).totalLeaderboard(eq(ColaApex.SOLO), regiones.capture(), eq(FiltroLeaderboard.SIN_FILTRO));
        assertThat(regiones.getValue()).containsExactly("na1");
        verify(otro, org.mockito.Mockito.never()).tomarRefresco(eq("la2"), anyInt(), any(), any(), any());
    }

    @Test
    void actualizadoEnEsElMasAntiguoYNuloSiNadaEstaPublicado() {
        when(repositorio.estados("la2")).thenReturn(Map.of(
                ColaApex.SOLO, new EstadoColaApex(EstadoApex.DISPONIBLE, AHORA.minusSeconds(60))));
        when(repositorio.estados("na1")).thenReturn(Map.of(
                ColaApex.SOLO, new EstadoColaApex(EstadoApex.DISPONIBLE, AHORA.minusSeconds(600))));
        when(repositorio.estados("la1")).thenReturn(Map.of(ColaApex.SOLO, EstadoColaApex.CARGANDO));
        when(repositorio.estados("br1")).thenReturn(Map.of());

        assertThat(servicio.leaderboard(ColaApex.SOLO, Optional.empty(), 0).actualizadoEn())
                .isEqualTo(AHORA.minusSeconds(600));
        assertThat(servicio.leaderboard(ColaApex.SOLO, Optional.of(Plataforma.LA1), 0).actualizadoEn()).isNull();
    }

    @Test
    void rechazaRegionesSinSnapshot() {
        assertThatThrownBy(() -> servicio.leaderboard(ColaApex.SOLO, Optional.of(Plataforma.EUW1), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void elFiltroLlegaIgualAlTotalYALaPagina() {
        estadosDisponibles(AHORA);
        for (var filtro : List.of(new FiltroLeaderboard("TOP", null), new FiltroLeaderboard(null, 157),
                new FiltroLeaderboard("MIDDLE", 238))) {
            servicio.leaderboard(ColaApex.SOLO, Optional.of(Plataforma.LA2), 1, filtro);

            verify(repositorio).totalLeaderboard(eq(ColaApex.SOLO), anyCollection(), eq(filtro));
            verify(repositorio).paginaLeaderboard(eq(ColaApex.SOLO), anyCollection(), eq(filtro), eq(100), eq(100));
        }
    }

    @Test
    void sinParametrosUsaSinFiltroYNoLoActiva() {
        estadosDisponibles(AHORA);

        servicio.leaderboard(ColaApex.SOLO, Optional.of(Plataforma.LA2), 0);

        verify(repositorio).totalLeaderboard(eq(ColaApex.SOLO), anyCollection(), eq(FiltroLeaderboard.SIN_FILTRO));
        assertThat(FiltroLeaderboard.SIN_FILTRO.activo()).isFalse();
        assertThat(new FiltroLeaderboard("TOP", null).activo()).isTrue();
        assertThat(new FiltroLeaderboard(null, 1).activo()).isTrue();
    }
}
