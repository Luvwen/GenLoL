package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ActualizacionServiceTest {

    private static final Instant ULTIMA_PARTIDA = Instant.parse("2026-12-01T20:00:00Z");

    private final IngestaRepositorio repositorio = mock(IngestaRepositorio.class);
    private final ImportacionService importacion = mock(ImportacionService.class);
    private final IngestaProperties props = new IngestaProperties(20, 2, Duration.ofSeconds(1), Duration.ofMinutes(5),
            Duration.ofMinutes(5), Duration.ofMinutes(1), 2);
    private final ActualizacionService servicio = new ActualizacionService(repositorio, importacion, props,
            Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC));
    private final RiotId riotId = RiotId.parsear("Equis#LAS");

    @BeforeEach
    void preparar() {
        when(repositorio.perfilPorRiotId("la2", "Equis", "LAS")).thenReturn(Optional.of(
                new IngestaRepositorio.PerfilParaActualizar(7, "puuid-x", "la2", Instant.parse("2026-12-01T21:00:00Z"))));
        when(repositorio.inicioUltimaPartida(7)).thenReturn(Optional.of(ULTIMA_PARTIDA));
        when(repositorio.reservarActualizacion(7, Duration.ofMinutes(5))).thenReturn(true);
        when(repositorio.marcarActualizado(7, Duration.ofMinutes(5))).thenReturn(Instant.parse("2026-12-06T12:05:00Z"));
    }

    @Test
    void pideSoloLasPartidasPosterioresALaUltimaGuardada() {
        when(importacion.importarNuevas("puuid-x", Plataforma.LA2, ULTIMA_PARTIDA)).thenReturn(3);

        var resultado = servicio.actualizar(Plataforma.LA2, riotId);

        assertThat(resultado.partidasNuevas()).isEqualTo(3);
        assertThat(resultado.proximaActualizacion()).isEqualTo(Instant.parse("2026-12-06T12:05:00Z"));
    }

    @Test
    void conLaImportacionInicialCortadaTraeLasMasNuevas() {
        when(repositorio.perfilPorRiotId("la2", "Equis", "LAS")).thenReturn(Optional.of(
                new IngestaRepositorio.PerfilParaActualizar(7, "puuid-x", "la2", null)));

        servicio.actualizar(Plataforma.LA2, riotId);

        verify(importacion).importarNuevas("puuid-x", Plataforma.LA2, null);
    }

    @Test
    void conCooldownActivoDevuelveElTiempoRestanteSinLlamarARiot() {
        when(repositorio.reservarActualizacion(7, Duration.ofMinutes(5))).thenReturn(false);
        when(repositorio.segundosParaActualizar(7)).thenReturn(184L);

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOfSatisfying(IngestaException.EnEspera.class, e -> assertThat(e.segundos()).isEqualTo(184));
        verifyNoInteractions(importacion);
    }

    @Test
    void siFallaRiotAplicaElCooldownCortoYNoMarcaActualizado() {
        when(importacion.importarNuevas(any(), any(), any())).thenThrow(new IngestaException.Reintentable(
                IngestaException.Reintentable.Motivo.RIOT, "Riot falló", null));

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOf(IngestaException.Reintentable.class);
        verify(repositorio).aplicarCooldownDeFallo(7, Duration.ofMinutes(1));
        verify(repositorio, never()).marcarActualizado(anyLong(), any());
    }

    @Test
    void elTopeGlobalRechazaYDevuelveLaReserva() {
        servicio.actualizar(Plataforma.LA2, riotId);
        servicio.actualizar(Plataforma.LA2, riotId);

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOfSatisfying(IngestaException.EnEspera.class, e -> assertThat(e.segundos()).isEqualTo(60));
        verify(repositorio).aplicarCooldownDeFallo(eq(7L), eq(Duration.ZERO));
    }

    @Test
    void perfilInexistenteNoReservaNiImporta() {
        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, RiotId.parsear("Otro#LAS")))
                .isInstanceOf(IngestaException.PerfilNoEncontrado.class);
        verify(repositorio, never()).reservarActualizacion(anyLong(), any());
        verifyNoInteractions(importacion);
    }
}
