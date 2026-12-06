package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.genlol.api.estilo.Rasgo;
import com.genlol.api.estilo.RasgoClasificado;
import com.genlol.api.estilo.RasgosDeEstilo;
import com.genlol.api.estilo.RasgosService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

/** El detalle de Partida con rasgos (KAN-31): cada Participante recibe los suyos y un fallo no tumba el detalle. */
class DetallePartidaServiceTest {

    private final LecturaRepositorio repositorio = mock(LecturaRepositorio.class);
    private final RasgosService rasgos = mock(RasgosService.class);
    private final DetallePartidaService servicio = new DetallePartidaService(repositorio, rasgos);

    private static Respuestas.Participante participante(String nombre) {
        return new Respuestas.Participante(nombre, "LAS", 100, "TOP", 1, true, false, 1, 2, 3, 100, 9000, 10000, 20,
                2000, new BigDecimal("7.5"), 1, EstadoNota.EVALUADA, List.of(), null);
    }

    private void leida() {
        var partida = new Respuestas.Partida("LA2_1", new Respuestas.Cola(420, "Solo/Dúo", true), null, 1800, "16.1.1",
                false, false, "v1", List.of(participante("Uno"), participante("Dos")));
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
    void unaPartidaInexistenteNoConsultaRasgos() {
        when(repositorio.partida("LA2_9")).thenReturn(Optional.empty());
        assertThat(servicio.partida("LA2_9")).isEmpty();
        verify(rasgos, never()).dePartida(anyLong());
    }
}
