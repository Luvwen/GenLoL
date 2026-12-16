package com.genlol.api.benchmark;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.genlol.api.evaluacion.DatosPartida;
import com.genlol.api.evaluacion.Metrica;
import com.genlol.api.modelo.Rol;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/** Benchmarks por tier y Rol (KAN-81): reglas puras, sin base. */
class BenchmarkTest {

    private static final String[] ROLES = {"TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY"};

    private static DatosPartida.Participante jugador(long id) {
        return new DatosPartida.Participante(id, (short) (id <= 5 ? 100 : 200), ROLES[(int) ((id - 1) % 5)], false, null,
                3, 3, 6, 180, 10000, 15000, 20, 5000);
    }

    private static DatosPartida partida(boolean evaluable, boolean remake, int duracion,
            UnaryOperator<DatosPartida.Participante> cambio) {
        List<DatosPartida.Participante> lista = new ArrayList<>();
        for (long id = 1; id <= 10; id++) {
            lista.add(cambio.apply(jugador(id)));
        }
        return new DatosPartida(1, evaluable, remake, duracion, lista);
    }

    private static Map<Long, Tier> todos(Tier tier) {
        Map<Long, Tier> m = new HashMap<>();
        for (long id = 1; id <= 10; id++) {
            m.put(id, tier);
        }
        return m;
    }

    private static double promedio(SumasDePartida.Suma a, SumasDePartida.Suma b) {
        return (a.suma() + b.suma()) / (a.cantidad() + b.cantidad());
    }

    @Test
    void elPromedioIncrementalDeLas7MetricasSumaPartidaAPartida() {
        SumasDePartida a = SumasDePartida.de(partida(true, false, 1800, p -> p), todos(Tier.GOLD));
        // Segunda Partida: el doble de cs, oro, visión y objetivos, y una sola muerte (KDA 9).
        SumasDePartida b = SumasDePartida.de(partida(true, false, 1800, p -> new DatosPartida.Participante(p.id(),
                p.equipo(), p.rol(), false, null, 3, 1, 6, 360, 20000, 15000, 40, 10000)), todos(Tier.GOLD));

        Map<Metrica, Double> esperado = Map.of(Metrica.KDA, 6.0, Metrica.PARTICIPACION_KILLS, 0.6,
                Metrica.PORCENTAJE_DANO, 0.2, Metrica.ORO_POR_MINUTO, 500.0, Metrica.CS_POR_MINUTO, 9.0,
                Metrica.VISION, 30.0, Metrica.OBJETIVOS, 7500.0);
        assertThat(esperado).hasSize(Metrica.values().length);
        for (Metrica m : Metrica.values()) {
            var clave = new SumasDePartida.ClaveTier("GOLD", "TOP", m.name());
            assertThat(a.porTier().get(clave).cantidad()).isEqualTo(2);
            assertThat(promedio(a.porTier().get(clave), b.porTier().get(clave))).isCloseTo(esperado.get(m), within(1e-9));
            var claveRol = new SumasDePartida.ClaveRol("TOP", m.name());
            assertThat(promedio(a.porRol().get(claveRol), b.porRol().get(claveRol))).isCloseTo(esperado.get(m), within(1e-9));
        }
    }

    @Test
    void conMenosDe10MuestrasDelTierSeUsaElPromedioDelRol() {
        BenchmarkRepositorio repo = mock(BenchmarkRepositorio.class);
        when(repo.deTier(Tier.GOLD, Rol.TOP, Metrica.KDA)).thenReturn(Optional.of(new Benchmark(9, 9, false)));
        when(repo.deRol(Rol.TOP, Metrica.KDA)).thenReturn(Optional.of(new Benchmark(3, 500, true)));
        BenchmarkService servicio = new BenchmarkService(repo);

        assertThat(servicio.consultar(Tier.GOLD, Rol.TOP, Metrica.KDA)).contains(new Benchmark(3, 500, true));

        when(repo.deTier(Tier.GOLD, Rol.TOP, Metrica.KDA)).thenReturn(Optional.of(new Benchmark(9, 10, false)));
        assertThat(servicio.consultar(Tier.GOLD, Rol.TOP, Metrica.KDA)).contains(new Benchmark(9, 10, false));
    }

    @Test
    void sinTierSeUsaElPromedioDelRolYSinDatosDelRolNoHayResultado() {
        BenchmarkRepositorio repo = mock(BenchmarkRepositorio.class);
        when(repo.deRol(Rol.JUNGLE, Metrica.VISION)).thenReturn(Optional.of(new Benchmark(25, 40, true)));
        BenchmarkService servicio = new BenchmarkService(repo);

        assertThat(servicio.consultar(null, Rol.JUNGLE, Metrica.VISION)).contains(new Benchmark(25, 40, true));
        verify(repo, never()).deTier(any(), any(), any());
        assertThat(servicio.consultar(null, Rol.TOP, Metrica.VISION)).isEmpty();
    }

    @Test
    void elTierEsElUltimoSnapshotPrevioAlInicioDeLaPartida() {
        Instant inicio = Instant.parse("2026-08-10T12:00:00Z");
        var registros = List.of(
                new TierDelParticipante.Registro(Instant.parse("2026-08-01T00:00:00Z"), "SILVER"),
                new TierDelParticipante.Registro(Instant.parse("2026-08-09T00:00:00Z"), "GOLD"),
                new TierDelParticipante.Registro(Instant.parse("2026-08-12T00:00:00Z"), "PLATINUM"));

        assertThat(TierDelParticipante.de(registros, inicio)).contains(Tier.GOLD);
        assertThat(TierDelParticipante.de(registros, Instant.parse("2026-08-09T00:00:00Z"))).contains(Tier.GOLD);
    }

    @Test
    void sinSnapshotPrevioElTierEsElActualYSinSnapshotsNoHayTier() {
        Instant inicio = Instant.parse("2026-07-30T12:00:00Z");
        var registros = List.of(
                new TierDelParticipante.Registro(Instant.parse("2026-08-05T00:00:00Z"), "SILVER"),
                new TierDelParticipante.Registro(Instant.parse("2026-08-12T00:00:00Z"), "PLATINUM"));

        assertThat(TierDelParticipante.de(registros, inicio)).contains(Tier.PLATINUM);
        assertThat(TierDelParticipante.de(List.of(), inicio)).isEmpty();
        assertThat(TierDelParticipante.de(List.of(new TierDelParticipante.Registro(inicio, "DESCONOCIDO")), inicio)).isEmpty();
    }

    @Test
    void laDivisionPorCeroDaValoresFinitosYSeExcluyenAbandonoRolNuloRemakeYColasNoEvaluables() {
        // Sin kills ni daño en todo el equipo y duración 0: ninguna Métrica es NaN ni infinita.
        SumasDePartida ceros = SumasDePartida.de(partida(true, false, 0, p -> new DatosPartida.Participante(p.id(),
                p.equipo(), p.rol(), false, null, 0, 0, 0, 0, 0, 0, 0, 0)), todos(Tier.IRON));
        assertThat(ceros.porRol()).hasSize(5 * Metrica.values().length);
        assertThat(ceros.porRol().values()).allSatisfy(s -> assertThat(Double.isFinite(s.suma())).isTrue());
        assertThat(ceros.porRol().get(new SumasDePartida.ClaveRol("TOP", "PARTICIPACION_KILLS")).suma()).isZero();
        assertThat(ceros.porRol().get(new SumasDePartida.ClaveRol("TOP", "PORCENTAJE_DANO")).suma()).isZero();

        // Abandono y Rol nulo no cuentan (los ids 1 y 2 son TOP y JUNGLE).
        SumasDePartida excluidos = SumasDePartida.de(partida(true, false, 1800, p -> p.id() == 1
                ? new DatosPartida.Participante(1, p.equipo(), p.rol(), true, 300, 3, 3, 6, 180, 10000, 15000, 20, 5000)
                : p.id() == 2 ? new DatosPartida.Participante(2, p.equipo(), null, false, null, 3, 3, 6, 180, 10000, 15000, 20, 5000)
                : p), todos(Tier.IRON));
        assertThat(excluidos.porRol().get(new SumasDePartida.ClaveRol("TOP", "KDA")).cantidad()).isEqualTo(1);
        assertThat(excluidos.porRol().get(new SumasDePartida.ClaveRol("JUNGLE", "KDA")).cantidad()).isEqualTo(1);

        assertThat(SumasDePartida.de(partida(true, true, 1800, p -> p), todos(Tier.IRON)).porRol()).isEmpty();
        assertThat(SumasDePartida.de(partida(false, false, 1800, p -> p), todos(Tier.IRON)).porTier()).isEmpty();
        // Sin tier: solo suma al Rol.
        SumasDePartida sinTier = SumasDePartida.de(partida(true, false, 1800, p -> p), Map.of());
        assertThat(sinTier.porTier()).isEmpty();
        assertThat(sinTier.porRol()).hasSize(5 * Metrica.values().length);
    }
}
