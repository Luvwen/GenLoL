package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RangoRiot;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class RangosDePartidaServiceTest {

    private static final RangoRiot SOLO = new RangoRiot("RANKED_SOLO_5x5", "GOLD", "II", 42, 40, 38);

    private final RiotClient riot = mock(RiotClient.class);
    private final IngestaRepositorio repositorio = mock(IngestaRepositorio.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final Reloj reloj = new Reloj();
    private RangosDePartidaService servicio = nuevo(5000);

    private RangosDePartidaService nuevo(int maximo) {
        doAnswer(i -> {
            i.<Consumer<TransactionStatus>>getArgument(0).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        return new RangosDePartidaService(riot, repositorio, tx, reloj, maximo);
    }

    @AfterEach
    void cerrar() {
        servicio.cerrar();
    }

    private static IngestaRepositorio.ParticipanteDePartida participante(int n) {
        return new IngestaRepositorio.ParticipanteDePartida(n, n, "puuid-" + n, "J" + n, "LAS", "la2", 100 + n);
    }

    private void partidaDe(int cantidad) {
        List<IngestaRepositorio.ParticipanteDePartida> lista = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) {
            lista.add(participante(i));
        }
        when(repositorio.participantesDePartida("LA2_1")).thenReturn(lista);
    }

    @Test
    void unaPartidaQueNoEstaGuardadaDaVacio() {
        when(repositorio.participantesDePartida("LA2_9")).thenReturn(List.of());

        assertThat(servicio.deLaPartida("LA2_9")).isEmpty();
        verify(riot, never()).rangosSiHayCupo(any(), any());
    }

    @Test
    void conUnRangoGuardadoDeHaceMenosDeUnaHoraNoLlamaARiot() {
        partidaDe(3);
        when(repositorio.rangoReciente(anyLong(), eq(420), eq(Duration.ofHours(1))))
                .thenReturn(Optional.of(new IngestaRepositorio.RangoGuardado(
                        new RangoImportado(420, "EMERALD", "IV", 10, 5, 5), reloj.instant().minus(Duration.ofMinutes(40)))));

        var rangos = servicio.deLaPartida("LA2_1").orElseThrow();

        assertThat(rangos).hasSize(3).allSatisfy(r -> {
            assertThat(r.tier()).isEqualTo("EMERALD");
            assertThat(r.division()).isEqualTo("IV");
            assertThat(r.lp()).isEqualTo(10);
        });
        assertThat(rangos.get(1).nivelInvocador()).isEqualTo(101);
        assertThat(rangos).extracting(RangosDePartidaService.RangoParticipante::posicion).containsExactly(0, 1, 2);
        verify(riot, never()).rangosSiHayCupo(any(), any());
    }

    @Test
    void elRangoDeLaBaseVenceUnaHoraDespuesDeSuRegistroNoDeSuLectura() {
        partidaDe(1);
        when(repositorio.rangoReciente(anyLong(), eq(420), any())).thenReturn(Optional.of(new IngestaRepositorio.RangoGuardado(
                new RangoImportado(420, "EMERALD", "IV", 10, 5, 5), reloj.instant().minus(Duration.ofMinutes(40)))))
                .thenReturn(Optional.empty());
        when(riot.rangosSiHayCupo(any(), any())).thenReturn(Optional.of(List.of(SOLO)));

        servicio.deLaPartida("LA2_1");
        reloj.avanzar(Duration.ofMinutes(19));
        assertThat(servicio.deLaPartida("LA2_1").orElseThrow().getFirst().tier()).isEqualTo("EMERALD");
        verify(riot, never()).rangosSiHayCupo(any(), any());

        reloj.avanzar(Duration.ofMinutes(2));       // pasó la hora desde el registro (no desde la lectura)
        assertThat(servicio.deLaPartida("LA2_1").orElseThrow().getFirst().tier()).isEqualTo("GOLD");
    }

    @Test
    void sinRegistroRecientePideARiotLoRegistraYLaSegundaVezSaleDeLaCache() {
        partidaDe(2);
        when(repositorio.rangoReciente(anyLong(), anyInt(), any())).thenReturn(Optional.empty());
        when(riot.rangosSiHayCupo(any(), eq(Plataforma.LA2))).thenReturn(Optional.of(List.of(SOLO,
                new RangoRiot("RANKED_FLEX_SR", "SILVER", "I", 5, 1, 1))));

        var primera = servicio.deLaPartida("LA2_1").orElseThrow();
        var segunda = servicio.deLaPartida("LA2_1").orElseThrow();

        assertThat(primera).isEqualTo(segunda);
        assertThat(primera.getFirst().tier()).isEqualTo("GOLD");
        assertThat(primera.getFirst().lp()).isEqualTo(42);
        verify(riot, times(2)).rangosSiHayCupo(any(), any());       // una por PUUID, no por pedido
        verify(repositorio, times(4)).registrarRango(anyLong(), any());     // solo y flex de cada Perfil
    }

    @Test
    void laCacheVenceDespuesDeUnaHora() {
        partidaDe(1);
        when(repositorio.rangoReciente(anyLong(), anyInt(), any())).thenReturn(Optional.empty());
        when(riot.rangosSiHayCupo(any(), any())).thenReturn(Optional.of(List.of(SOLO)));

        servicio.deLaPartida("LA2_1");
        reloj.avanzar(Duration.ofMinutes(59));
        servicio.deLaPartida("LA2_1");
        verify(riot, times(1)).rangosSiHayCupo(any(), any());

        reloj.avanzar(Duration.ofMinutes(2));
        servicio.deLaPartida("LA2_1");
        verify(riot, times(2)).rangosSiHayCupo(any(), any());
    }

    @Test
    void unErrorDeRiotDejaElRangoNuloYSeReintentaRecienAlMinuto() {
        partidaDe(1);
        when(repositorio.rangoReciente(anyLong(), anyInt(), any())).thenReturn(Optional.empty());
        when(riot.rangosSiHayCupo(any(), any())).thenThrow(new RiotException.NoDisponible("HTTP 429", null))
                .thenReturn(Optional.of(List.of(SOLO)));

        var fallo = servicio.deLaPartida("LA2_1").orElseThrow();
        assertThat(fallo.getFirst().tier()).isNull();
        assertThat(fallo.getFirst().lp()).isNull();
        assertThat(fallo.getFirst().nivelInvocador()).isEqualTo(100);

        reloj.avanzar(Duration.ofSeconds(30));
        assertThat(servicio.deLaPartida("LA2_1").orElseThrow().getFirst().tier()).isNull();
        verify(riot, times(1)).rangosSiHayCupo(any(), any());

        reloj.avanzar(Duration.ofSeconds(31));
        assertThat(servicio.deLaPartida("LA2_1").orElseThrow().getFirst().tier()).isEqualTo("GOLD");
        verify(riot, times(2)).rangosSiHayCupo(any(), any());
    }

    @Test
    void sinCupoInmediatoElRangoQuedaNuloYNoSeCacheaParaReintentarEnLaProxima() {
        partidaDe(1);
        when(repositorio.rangoReciente(anyLong(), anyInt(), any())).thenReturn(Optional.empty());
        when(riot.rangosSiHayCupo(any(), any())).thenReturn(Optional.empty())
                .thenReturn(Optional.of(List.of(SOLO)));

        assertThat(servicio.deLaPartida("LA2_1").orElseThrow().getFirst().tier()).isNull();
        verify(repositorio, never()).registrarRango(anyLong(), any());
        assertThat(servicio.deLaPartida("LA2_1").orElseThrow().getFirst().tier()).isEqualTo("GOLD");
    }

    @Test
    void unJugadorSinRangoOCuentaSinLeagueVieneNuloConSuNivelYSeCacheaComoConocido() {
        partidaDe(2);
        when(repositorio.rangoReciente(anyLong(), anyInt(), any())).thenReturn(Optional.empty());
        when(riot.rangosSiHayCupo(eq("puuid-0"), any())).thenReturn(Optional.of(List.of()));
        when(riot.rangosSiHayCupo(eq("puuid-1"), any())).thenThrow(new RiotException.NoEncontrado());

        var rangos = servicio.deLaPartida("LA2_1").orElseThrow();
        servicio.deLaPartida("LA2_1");

        assertThat(rangos).allSatisfy(r -> assertThat(r.tier()).isNull());
        assertThat(rangos.get(0).nivelInvocador()).isEqualTo(100);
        verify(riot, times(2)).rangosSiHayCupo(any(), any());
    }

    @Test
    void lasLlamadasConcurrentesAlMismoPuuidHacenUnaSolaLlamadaARiot() throws Exception {
        partidaDe(1);
        when(repositorio.rangoReciente(anyLong(), anyInt(), any())).thenReturn(Optional.empty());
        var dentro = new CountDownLatch(1);
        var suelta = new CountDownLatch(1);
        var llamadas = new AtomicInteger();
        when(riot.rangosSiHayCupo(any(), any())).thenAnswer(i -> {
            llamadas.incrementAndGet();
            dentro.countDown();
            suelta.await();
            return Optional.of(List.of(SOLO));
        });
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> pedidos = new ArrayList<>();
            pedidos.add(pool.submit(() -> servicio.deLaPartida("LA2_1")));
            dentro.await();                         // el primero ya está dentro de Riot
            for (int i = 0; i < 7; i++) {
                pedidos.add(pool.submit(() -> servicio.deLaPartida("LA2_1")));
            }
            Thread.sleep(200);                      // los demás esperan al primero
            suelta.countDown();
            for (Future<?> f : pedidos) {
                @SuppressWarnings("unchecked")
                Optional<List<RangosDePartidaService.RangoParticipante>> r = (Optional<List<RangosDePartidaService.RangoParticipante>>) f.get();
                assertThat(r.orElseThrow().getFirst().tier()).isEqualTo("GOLD");
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(llamadas).hasValue(1);
    }

    @Test
    void laCacheTieneTamanoMaximoYEvictaLaMasVieja() {
        servicio.cerrar();
        servicio = nuevo(2);
        when(repositorio.rangoReciente(anyLong(), anyInt(), any())).thenReturn(Optional.empty());
        when(riot.rangosSiHayCupo(any(), any())).thenReturn(Optional.of(List.of(SOLO)));

        // En secuencia (no vía deLaPartida, que resuelve en paralelo) para que el orden de
        // inserción y evicción sea determinista.
        for (int n = 0; n < 3; n++) {
            servicio.rangoDe(participante(n), Plataforma.LA2);
        }
        verify(riot, times(3)).rangosSiHayCupo(any(), any());

        servicio.rangoDe(participante(2), Plataforma.LA2);     // sigue en la cache
        verify(riot, times(3)).rangosSiHayCupo(any(), any());

        servicio.rangoDe(participante(0), Plataforma.LA2);     // el más viejo se evictó: se vuelve a pedir
        verify(riot, times(4)).rangosSiHayCupo(any(), any());
    }

    private static int anyInt() {
        return org.mockito.ArgumentMatchers.anyInt();
    }

    private static final class Reloj extends Clock {
        private Instant ahora = Instant.parse("2026-01-01T00:00:00Z");

        synchronized void avanzar(Duration d) {
            ahora = ahora.plus(d);
        }

        @Override
        public synchronized Instant instant() {
            return ahora;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
