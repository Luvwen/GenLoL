package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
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
import org.springframework.dao.DataAccessResourceFailureException;

class ActualizacionServiceTest {

    private static final Instant PROXIMA = Instant.parse("2026-12-06T12:05:00Z");

    private final IngestaRepositorio repositorio = mock(IngestaRepositorio.class);
    private final ImportacionService importacion = mock(ImportacionService.class);
    private final IngestaProperties props = new IngestaProperties(20, 2, Duration.ofSeconds(1), Duration.ofMinutes(5),
            Duration.ofMinutes(5), Duration.ofMinutes(1), 2, Duration.ofMinutes(10));
    private final ActualizacionService servicio = new ActualizacionService(repositorio, importacion, props,
            Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC));
    private final RiotId riotId = RiotId.parsear("Equis#LAS");

    @BeforeEach
    void preparar() {
        when(repositorio.perfilPorRiotId("la2", "Equis", "LAS"))
                .thenReturn(Optional.of(new IngestaRepositorio.PerfilParaActualizar(7, "puuid-x")));
        when(repositorio.reservarActualizacion(7, Duration.ofMinutes(5))).thenReturn(true);
        when(repositorio.marcarActualizado(7, Duration.ofMinutes(5))).thenReturn(PROXIMA);
    }

    private static IngestaException.Reintentable reintentable(IngestaException.Reintentable.Motivo motivo) {
        return new IngestaException.Reintentable(motivo, "falla", null);
    }

    @Test
    void importaLasNuevasYDevuelveCantidadYProximaFecha() {
        when(importacion.importarNuevas(7L, "puuid-x", Plataforma.LA2)).thenReturn(3);

        var resultado = servicio.actualizar(Plataforma.LA2, riotId);

        assertThat(resultado.partidasNuevas()).isEqualTo(3);
        assertThat(resultado.proximaActualizacion()).isEqualTo(PROXIMA);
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
        when(importacion.importarNuevas(anyLong(), any(), any())).thenThrow(reintentable(IngestaException.Reintentable.Motivo.RIOT));

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOf(IngestaException.Reintentable.class);
        verify(repositorio).fijarCooldown(7, Duration.ofMinutes(1));
        verify(repositorio, never()).marcarActualizado(anyLong(), any());
    }

    @Test
    void siFallaLaBaseAlMarcarAplicaElCooldownCorto() {
        when(importacion.importarNuevas(anyLong(), any(), any())).thenReturn(1);
        when(repositorio.marcarActualizado(7, Duration.ofMinutes(5))).thenThrow(new DataAccessResourceFailureException("caída"));

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOfSatisfying(IngestaException.Reintentable.class,
                        e -> assertThat(e.motivo()).isEqualTo(IngestaException.Reintentable.Motivo.BASE));
        verify(repositorio).fijarCooldown(7, Duration.ofMinutes(1));
    }

    @Test
    void conElCupoLlenoDevuelveLaReservaSinCastigarAlPerfil() {
        when(importacion.importarNuevas(anyLong(), any(), any())).thenThrow(reintentable(IngestaException.Reintentable.Motivo.OCUPADO));

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOf(IngestaException.Reintentable.class);
        verify(repositorio).fijarCooldown(7, Duration.ZERO);
        verify(repositorio, never()).fijarCooldown(7, Duration.ofMinutes(1));
    }

    @Test
    void elTopeGlobalRechazaYDevuelveLaReserva() {
        servicio.actualizar(Plataforma.LA2, riotId);
        servicio.actualizar(Plataforma.LA2, riotId);

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOfSatisfying(IngestaException.EnEspera.class, e -> assertThat(e.segundos()).isEqualTo(60));
        verify(repositorio).fijarCooldown(7, Duration.ZERO);
    }

    @Test
    void siNoSePuedeDevolverLaReservaIgualRespondeEnEspera() {
        doThrow(new DataAccessResourceFailureException("caída")).when(repositorio).fijarCooldown(anyLong(), any());
        servicio.actualizar(Plataforma.LA2, riotId);
        servicio.actualizar(Plataforma.LA2, riotId);

        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, riotId))
                .isInstanceOf(IngestaException.EnEspera.class);
    }

    @Test
    void perfilInexistenteNoReservaNiImporta() {
        assertThatThrownBy(() -> servicio.actualizar(Plataforma.LA2, RiotId.parsear("Otro#LAS")))
                .isInstanceOf(IngestaException.PerfilNoEncontrado.class);
        verify(repositorio, never()).reservarActualizacion(anyLong(), any());
        verifyNoInteractions(importacion);
    }
}
