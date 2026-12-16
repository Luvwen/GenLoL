package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.genlol.api.benchmark.Benchmark;
import com.genlol.api.benchmark.BenchmarksDeParticipante;
import com.genlol.api.benchmark.Tier;
import com.genlol.api.estilo.Rasgo;
import com.genlol.api.evaluacion.Metrica;
import com.genlol.api.estilo.RasgoClasificado;
import com.genlol.api.estilo.RasgosDeEstilo;
import com.genlol.api.estilo.RasgosService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;

/** El detalle de Partida con rasgos (KAN-31): cada Participante recibe los suyos y un fallo no tumba el detalle. */
class DetallePartidaServiceTest {

    private static final Respuestas.Build BUILD = new Respuestas.Build(8000, List.of(8005), null, null,
            List.of(new Respuestas.EventoItem(5, 1055, false)), List.of(1));

    private final LecturaRepositorio repositorio = mock(LecturaRepositorio.class);
    private final RasgosService rasgos = mock(RasgosService.class);
    private final com.genlol.api.benchmark.BenchmarkService benchmarks = mock(com.genlol.api.benchmark.BenchmarkService.class);
    private final DetallePartidaService servicio = new DetallePartidaService(repositorio, rasgos, benchmarks);

    private static Respuestas.Participante participante(String nombre) {
        return new Respuestas.Participante(nombre, "LAS", 100, "TOP", 1, true, false, 1, 2, 3, 100, 9000, 10000, 20,
                2000, new BigDecimal("7.5"), 1, EstadoNota.EVALUADA, List.of(), null, Collections.nCopies(7, null),
                null, null, null, null, null, false, null, null, null, null, null, null, 0, null);
    }

    private void leida() {
        var partida = new Respuestas.Partida("LA2_1", new Respuestas.Cola(420, "Solo/Dúo", true), null, 1800, "16.1.1",
                false, false, "v1", List.of(), List.of(participante("Uno"), participante("Dos")));
        when(repositorio.partida("LA2_1")).thenReturn(Optional.of(new LecturaRepositorio.PartidaLeida(7, partida, List.of(70L, 71L))));
    }

    @Test
    void cadaParticipanteRecibeSusRasgosYLosQueFaltanQuedanSinDatos() {
        leida();
        var fuerte = new RasgosDeEstilo(RasgosDeEstilo.Estado.CLASIFICADO,
                List.of(new RasgoClasificado(Rasgo.CS_10, 80, 50, 60, 30)), List.of());
        when(rasgos.dePartida(7)).thenReturn(Map.of(70L, fuerte));

        List<Respuestas.Participante> p = servicio.partida("LA2_1").orElseThrow().participantes();

        assertThat(p.get(0).nombre()).isEqualTo("Uno");
        assertThat(p.get(0).rasgos().estado()).isEqualTo("CLASIFICADO");
        assertThat(p.get(0).rasgos().fortalezas()).extracting(Respuestas.Rasgo::rasgo).containsExactly("CS_10");
        assertThat(p.get(1).rasgos().estado()).isEqualTo("SIN_DATOS");
    }

    @Test
    void siLosRasgosFallanElDetalleSaleIgualConSinDatos() {
        leida();
        when(rasgos.dePartida(7)).thenThrow(new QueryTimeoutException("timeout"));

        Respuestas.Partida partida = servicio.partida("LA2_1").orElseThrow();

        assertThat(partida.participantes()).hasSize(2).allSatisfy(p -> {
            assertThat(p.nota()).isEqualByComparingTo("7.5");
            assertThat(p.rasgos().estado()).isEqualTo("SIN_DATOS");
        });
    }

    @Test
    void losDiezParticipantesRecibenSusRasgosYConservanSuEquipamiento() {
        List<Respuestas.Participante> diez = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        Map<Long, RasgosDeEstilo> porId = new HashMap<>();
        for (int i = 0; i < 10; i++) {
            Respuestas.Participante p = participante("J" + i);
            diez.add(new Respuestas.Participante(p.nombre(), p.etiqueta(), i < 5 ? 100 : 200, p.rol(), p.campeonId(),
                    i < 5, false, 1, 2, 3, 100, 9000, 10000, 20, 2000, p.nota(), i + 1, p.estado(), List.of(), null,
                    Arrays.asList(3006, null, null, null, null, null, 3340), 4, 14, 8005, 8100, 16, i == 0, BUILD, 5000, 10, 3, 2, 30, i, null));
            ids.add(100L + i);
            porId.put(100L + i, new RasgosDeEstilo(RasgosDeEstilo.Estado.CLASIFICADO,
                    List.of(new RasgoClasificado(Rasgo.CS_10, 80, 50, 60, 30)), List.of()));
        }
        var partida = new Respuestas.Partida("LA2_2", new Respuestas.Cola(420, "Solo/Dúo", true), null, 1800, "16.1.1",
                false, false, "v1", List.of(), diez);
        when(repositorio.partida("LA2_2")).thenReturn(Optional.of(new LecturaRepositorio.PartidaLeida(8, partida, ids)));
        when(rasgos.dePartida(8)).thenReturn(porId);

        List<Respuestas.Participante> p = servicio.partida("LA2_2").orElseThrow().participantes();

        assertThat(p).hasSize(10).allSatisfy(x -> {
            assertThat(x.rasgos().estado()).isEqualTo("CLASIFICADO");
            assertThat(x.items()).containsExactly(3006, null, null, null, null, null, 3340);
            assertThat(x.runaPrincipal()).isEqualTo(8005);
            assertThat(x.build()).isEqualTo(BUILD);
        });
        assertThat(p.get(0).duo()).isTrue();
    }

    @Test
    void unaPartidaInexistenteNoConsultaRasgos() {
        when(repositorio.partida("LA2_9")).thenReturn(Optional.empty());
        assertThat(servicio.partida("LA2_9")).isEmpty();
        verify(rasgos, never()).dePartida(anyLong());
    }

    @Test
    void siLosBenchmarksFallanElDetalleSaleConBenchmarkNullEnTodosLosParticipantes() {
        leida();
        when(benchmarks.dePartida(7)).thenThrow(new DataAccessResourceFailureException("caida"));

        Respuestas.Partida partida = servicio.partida("LA2_1").orElseThrow();

        assertThat(partida.participantes()).hasSize(2).allSatisfy(p -> {
            assertThat(p.benchmark()).isNull();
            assertThat(p.nota()).isEqualByComparingTo("7.5");
        });
    }

    @Test
    void unPromedioNoFinitoSeOmiteDeLasMetricas() {
        leida();
        Map<Metrica, Benchmark> porMetrica = new java.util.EnumMap<>(Metrica.class);
        porMetrica.put(Metrica.KDA, new Benchmark(Double.NaN, 5, false));
        porMetrica.put(Metrica.VISION, new Benchmark(Double.POSITIVE_INFINITY, 5, false));
        porMetrica.put(Metrica.CS_POR_MINUTO, new Benchmark(6.5, 5, false));
        when(benchmarks.dePartida(7)).thenReturn(Map.of(70L, new BenchmarksDeParticipante(Tier.GOLD, porMetrica)));

        Respuestas.BenchmarkParticipante b = servicio.partida("LA2_1").orElseThrow().participantes().get(0).benchmark();

        assertThat(b.tier()).isEqualTo("GOLD");
        assertThat(b.metricas()).extracting(Respuestas.BenchmarkMetrica::metrica).containsExactly("CS_POR_MINUTO");
    }
}
