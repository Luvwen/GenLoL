package com.genlol.api.apex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.EntradaApexRiot;
import com.genlol.api.riot.LigaApexRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;
import com.genlol.api.riot.TierApex;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

class ApexSnapshotServiceTest {

    private static final Instant AHORA = Instant.parse("2026-12-16T12:00:00Z");
    private static final Duration TTL = Duration.ofHours(1);
    private static final Duration LEASE = Duration.ofMinutes(5);

    private final RiotClient riot = mock(RiotClient.class);
    private final ApexRepositorio repositorio = mock(ApexRepositorio.class);
    private final Clock reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
    /** Ejecutor manual: el refresco no corre hasta que el test lo pide, como en segundo plano. */
    private final List<Runnable> pendientes = new ArrayList<>();
    private final Executor manual = pendientes::add;

    private ApexSnapshotService servicio(Executor ejecutor) {
        return new ApexSnapshotService(riot, repositorio, TransactionOperations.withoutTransaction(), reloj, TTL, LEASE, ejecutor);
    }

    private static LigaApexRiot liga(TierApex tier, String puuid) {
        return new LigaApexRiot(tier.name(), "q", List.of(new EntradaApexRiot(puuid, 100, "I", 5, 5, false, false,
                false, false)));
    }

    private void rivalConDatos() {
        for (TierApex tier : TierApex.values()) {
            when(riot.ligaApexSiHayCupo(any(), any(), eq(tier))).thenReturn(Optional.of(liga(tier, "p-" + tier.name())));
        }
    }

    private void leerSinNada() {
        when(repositorio.estados(anyString())).thenReturn(Map.of(ColaApex.SOLO, EstadoColaApex.CARGANDO,
                ColaApex.FLEX, EstadoColaApex.CARGANDO));
        when(repositorio.jugadores(anyString())).thenReturn(List.of());
    }

    @Test
    void refrescaPasadoElTtlYMientrasTantoSirveLoAnterior() {
        rivalConDatos();
        var anterior = List.of(new JugadorApex("viejo", null, null));
        when(repositorio.estados("la2")).thenReturn(Map.of(
                ColaApex.SOLO, new EstadoColaApex(EstadoApex.DISPONIBLE, AHORA.minus(Duration.ofHours(2))),
                ColaApex.FLEX, new EstadoColaApex(EstadoApex.DISPONIBLE, AHORA.minus(Duration.ofHours(2)))));
        when(repositorio.jugadores("la2")).thenReturn(anterior);
        when(repositorio.tomarRefresco(eq("la2"), anyInt(), eq(AHORA), eq(TTL), eq(LEASE))).thenReturn(true);
        ApexSnapshotService servicio = servicio(manual);

        SnapshotApex snapshot = servicio.leer(Plataforma.LA2);

        assertThat(snapshot.jugadores()).isEqualTo(anterior);       // responde ya, con lo publicado
        assertThat(pendientes).hasSize(2);                          // un refresco por cola, sin haber corrido
        verify(riot, never()).ligaApexSiHayCupo(any(), any(), any());
        pendientes.forEach(Runnable::run);
        verify(riot, times(6)).ligaApexSiHayCupo(eq(Plataforma.LA2), any(), any());      // 3 tiers x 2 colas
        verify(repositorio, times(2)).publicar(eq("la2"), anyInt(), any(), eq(AHORA), eq(AHORA));
    }

    @Test
    void noRefrescaSiLoPublicadoEsReciente() {
        leerSinNada();
        when(repositorio.tomarRefresco(anyString(), anyInt(), any(), any(), any())).thenReturn(false);

        servicio(manual).leer(Plataforma.NA1);

        assertThat(pendientes).isEmpty();
        verify(riot, never()).ligaApexSiHayCupo(any(), any(), any());
        verify(repositorio, never()).publicar(anyString(), anyInt(), any(), any(), any());
    }

    @Test
    void unSoloRefrescoPorRegionYColaAunqueLleguenLecturasConcurrentes() throws Exception {
        leerSinNada();
        when(repositorio.tomarRefresco(anyString(), anyInt(), any(), any(), any())).thenReturn(true);
        CountDownLatch enRiot = new CountDownLatch(1);
        CountDownLatch suelta = new CountDownLatch(1);
        AtomicInteger llamadas = new AtomicInteger();
        when(riot.ligaApexSiHayCupo(any(), any(), any())).thenAnswer(i -> {
            llamadas.incrementAndGet();
            enRiot.countDown();
            suelta.await(5, TimeUnit.SECONDS);
            return Optional.of(liga(i.getArgument(2), "p"));
        });
        ExecutorService hilos = Executors.newFixedThreadPool(8);
        ExecutorService refrescos = Executors.newCachedThreadPool();
        try {
            ApexSnapshotService servicio = servicio(refrescos);
            servicio.leer(Plataforma.BR1);
            assertThat(enRiot.await(5, TimeUnit.SECONDS)).isTrue();
            List<Future<SnapshotApex>> lecturas = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                lecturas.add(hilos.submit(() -> servicio.leer(Plataforma.BR1)));
            }
            for (Future<SnapshotApex> lectura : lecturas) {
                lectura.get(5, TimeUnit.SECONDS);       // las lecturas no esperan al refresco
            }
            suelta.countDown();
            refrescos.shutdown();
            assertThat(refrescos.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            suelta.countDown();
            hilos.shutdownNow();
            refrescos.shutdownNow();
        }

        verify(repositorio, times(1)).publicar(eq("br1"), eq(420), any(), any(), any());
        verify(repositorio, times(1)).publicar(eq("br1"), eq(440), any(), any(), any());
        assertThat(llamadas.get()).isEqualTo(6);        // 3 tiers x 2 colas, una sola vez
    }

    @Test
    void sinCupoNoPublicaRegistraFallaConBackoffYNoBloquea() {
        leerSinNada();
        when(repositorio.tomarRefresco(anyString(), anyInt(), any(), any(), any())).thenReturn(true);
        when(riot.ligaApexSiHayCupo(any(), any(), any())).thenReturn(Optional.empty());
        when(repositorio.fallasConsecutivas(anyString(), anyInt())).thenReturn(2);
        ApexSnapshotService servicio = servicio(manual);

        SnapshotApex snapshot = servicio.leer(Plataforma.LA1);      // no bloquea: vuelve sin haber refrescado

        assertThat(snapshot.solo().estado()).isEqualTo(EstadoApex.CARGANDO);
        pendientes.forEach(Runnable::run);
        verify(repositorio, never()).publicar(anyString(), anyInt(), any(), any(), any());
        verify(repositorio).registrarFalla("la1", 420, AHORA.plus(Duration.ofMinutes(4)), AHORA);      // 1 min x 2^2
        verify(repositorio).registrarFalla("la1", 440, AHORA.plus(Duration.ofMinutes(4)), AHORA);
    }

    @Test
    void elBackoffDuplicaDesdeUnMinutoConTopeDeTreintaMinutos() {
        assertThat(ApexSnapshotService.backoff(0)).isEqualTo(Duration.ofMinutes(1));
        assertThat(ApexSnapshotService.backoff(1)).isEqualTo(Duration.ofMinutes(2));
        assertThat(ApexSnapshotService.backoff(4)).isEqualTo(Duration.ofMinutes(16));
        assertThat(ApexSnapshotService.backoff(5)).isEqualTo(Duration.ofMinutes(30));
        assertThat(ApexSnapshotService.backoff(500)).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void laFallaDeUnaRegionNoInvalidaLasDemas() {
        rivalConDatos();
        when(riot.ligaApexSiHayCupo(eq(Plataforma.LA2), any(), any())).thenThrow(new RiotException.NoDisponible("HTTP 503", null));
        ApexSnapshotService servicio = servicio(manual);

        servicio.refrescar(Plataforma.LA2, ColaApex.SOLO, AHORA);
        servicio.refrescar(Plataforma.NA1, ColaApex.SOLO, AHORA);

        verify(repositorio).registrarFalla(eq("la2"), eq(420), any(), eq(AHORA));
        verify(repositorio, never()).publicar(eq("la2"), anyInt(), any(), any(), any());
        ArgumentCaptor<java.util.Collection<FilaApex>> filas = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(repositorio).publicar(eq("na1"), eq(420), filas.capture(), eq(AHORA), eq(AHORA));
        assertThat(filas.getValue()).hasSize(3);
        verify(repositorio, never()).registrarFalla(eq("na1"), anyInt(), any(), any());
    }

    @Test
    void unaFallaAlPublicarConservaElAnteriorYRegistraLaFalla() {
        rivalConDatos();
        org.mockito.Mockito.doThrow(new IllegalStateException("boom")).when(repositorio)
                .publicar(anyString(), anyInt(), any(), any(), any());

        servicio(manual).refrescar(Plataforma.BR1, ColaApex.FLEX, AHORA);

        verify(repositorio).registrarFalla(eq("br1"), eq(440), any(), any());
    }

    @Test
    void unaLigaVaciaNoPublicaRegistraFallaYConservaElAnterior() {
        for (TierApex tier : TierApex.values()) {
            when(riot.ligaApexSiHayCupo(any(), any(), eq(tier)))
                    .thenReturn(Optional.of(new LigaApexRiot(tier.name(), "q", List.of())));
        }
        when(repositorio.fallasConsecutivas("na1", 420)).thenReturn(0);

        servicio(manual).refrescar(Plataforma.NA1, ColaApex.SOLO, AHORA);

        verify(repositorio, never()).publicar(anyString(), anyInt(), any(), any(), any());
        verify(repositorio).registrarFalla("na1", 420, AHORA.plus(Duration.ofMinutes(1)), AHORA);
    }

    @Test
    void rechazaLasRegionesFueraDeLaListaBlanca() {
        ApexSnapshotService servicio = servicio(manual);

        assertThatThrownBy(() -> servicio.leer(Plataforma.EUW1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.leer(null)).isInstanceOf(IllegalArgumentException.class);
        verify(repositorio, never()).tomarRefresco(anyString(), anyInt(), any(), any(), any());
        assertThat(ApexSnapshotService.REGIONES_APEX)
                .containsExactlyInAnyOrder(Plataforma.LA2, Plataforma.LA1, Plataforma.NA1, Plataforma.BR1);
    }
}
