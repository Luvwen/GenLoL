package com.genlol.api.estilo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.genlol.api.estilo.Clasificador.Media;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

/** Agregación de los rasgos de un jugador con un personaje (KAN-32, KAN-86), sin base de datos. */
class RasgosDePersonajeTest {

    private final MediasRepositorio repositorio = mock(MediasRepositorio.class);
    private final RasgosService servicio = new RasgosService(repositorio);

    private static MediasRepositorio.Participante partida(String rol, Map<Rasgo, Double> valores) {
        return new MediasRepositorio.Participante(103, rol, true, valores);
    }

    private static List<MediasRepositorio.Participante> partidas(int n, String rol, double cs) {
        List<MediasRepositorio.Participante> lista = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            lista.add(partida(rol, Map.of(Rasgo.CS_10, cs)));
        }
        return lista;
    }

    private void partidasDelJugador(List<MediasRepositorio.Participante> lista) {
        when(repositorio.delPersonajeEnLaTemporada(1, 103, RasgosService.COLAS_DEL_PERSONAJE)).thenReturn(lista);
    }

    private static Map<Rasgo, Media> cs(double media, long cantidad) {
        return Map.of(Rasgo.CS_10, new Media(media * cantidad, cantidad));
    }

    @Test
    void usaSoloSoloDuoYFlex() {
        assertThat(RasgosService.COLAS_DEL_PERSONAJE).containsExactlyInAnyOrder(420, 440);
    }

    @Test
    void unaSolaPartidaAlcanzaYUsaSuRol() {
        when(repositorio.mediasDelPersonaje(103)).thenReturn(Map.of("MIDDLE", cs(50, 40)));
        partidasDelJugador(partidas(1, "MIDDLE", 80));

        RasgosDePersonaje r = servicio.dePersonaje(1, 103);

        assertThat(r.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(r.rol()).isEqualTo("MIDDLE");
        assertThat(r.partidasUsadas()).isEqualTo(1);
        assertThat(r.fortalezas()).singleElement().satisfies(f -> {
            assertThat(f.rasgo()).isEqualTo(Rasgo.CS_10);
            assertThat(f.diferenciaPorcentual()).isCloseTo(60.0, within(1e-9));
        });
    }

    @Test
    void conPartidasEnDosRolesUsaTodasYElRolQuedaNull() {
        when(repositorio.mediasDelPersonaje(103)).thenReturn(Map.of("MIDDLE", cs(50, 40), "TOP", cs(50, 40)));
        List<MediasRepositorio.Participante> lista = new ArrayList<>(partidas(3, "MIDDLE", 80));
        lista.addAll(partidas(2, "TOP", 80));
        partidasDelJugador(lista);

        RasgosDePersonaje r = servicio.dePersonaje(1, 103);

        assertThat(r.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(r.rol()).isNull();
        assertThat(r.partidasUsadas()).isEqualTo(5);
        assertThat(r.fortalezas()).singleElement().satisfies(f -> assertThat(f.muestra()).isEqualTo(5));
        verify(repositorio).mediasDelPersonaje(103);
    }

    @Test
    void cadaPartidaSeComparaContraLaMediaDeSuRolPorRatio() {
        // MIDDLE media 100, TOP media 10. Partidas: 130 en MIDDLE (ratio 1,3) y 10 en TOP (ratio 1).
        // El promedio de ratios es 1,15: dentro del umbral. Promediar crudo (70) contra una media
        // cualquiera daría otro resultado.
        when(repositorio.mediasDelPersonaje(103)).thenReturn(Map.of("MIDDLE", cs(100, 20), "TOP", cs(10, 20)));
        partidasDelJugador(List.of(partida("MIDDLE", Map.of(Rasgo.CS_10, 130.0)),
                partida("TOP", Map.of(Rasgo.CS_10, 10.0))));
        RasgosDePersonaje parejo = servicio.dePersonaje(1, 103);
        assertThat(parejo.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(parejo.fortalezas()).isEmpty();
        assertThat(parejo.puntosDebiles()).isEmpty();

        // 150 en MIDDLE (1,5) y 12 en TOP (1,2): promedio 1,35, fortaleza de +35 %.
        partidasDelJugador(List.of(partida("MIDDLE", Map.of(Rasgo.CS_10, 150.0)),
                partida("TOP", Map.of(Rasgo.CS_10, 12.0))));
        assertThat(servicio.dePersonaje(1, 103).fortalezas()).singleElement()
                .satisfies(f -> assertThat(f.diferenciaPorcentual()).isCloseTo(35.0, within(1e-9)));
    }

    @Test
    void unaMediaConUnaSolaPartidaSeUsa() {
        when(repositorio.mediasDelPersonaje(103)).thenReturn(Map.of("MIDDLE", cs(50, 1)));
        partidasDelJugador(partidas(2, "MIDDLE", 20));

        RasgosDePersonaje r = servicio.dePersonaje(1, 103);

        assertThat(r.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(r.puntosDebiles()).singleElement()
                .satisfies(f -> assertThat(f.diferenciaPorcentual()).isCloseTo(-60.0, within(1e-9)));
    }

    @Test
    void sinPartidasEsInsuficienteYNoConsultaMedias() {
        partidasDelJugador(List.of());

        assertThat(servicio.dePersonaje(1, 103)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
        verify(repositorio, never()).mediasDelPersonaje(ArgumentMatchers.anyInt());
    }

    @Test
    void lasNoClasificablesNoCuentan() {
        partidasDelJugador(List.of(new MediasRepositorio.Participante(103, "MIDDLE", false, Map.of(Rasgo.CS_10, 80.0)),
                partida("MIDDLE", Map.of())));   // sin valores (anterior a V8)

        assertThat(servicio.dePersonaje(1, 103)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
    }

    @Test
    void sinMediaConQueCompararEsInsuficiente() {
        when(repositorio.mediasDelPersonaje(103)).thenReturn(Map.of());
        partidasDelJugador(partidas(8, "MIDDLE", 80));

        assertThat(servicio.dePersonaje(1, 103)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
    }

    @Test
    void unaMediaPorDebajoDeLaMinimaNoAportaAEseRasgo() {
        when(repositorio.mediasDelPersonaje(103)).thenReturn(Map.of("MIDDLE", cs(0.5, 40)));   // mínima de CS_10: 1,0
        partidasDelJugador(partidas(3, "MIDDLE", 80));

        assertThat(servicio.dePersonaje(1, 103)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
    }

    @Test
    void parejoConLaMediaQuedaOkSinRasgosDestacados() {
        when(repositorio.mediasDelPersonaje(103)).thenReturn(Map.of("MIDDLE", cs(50, 40)));
        partidasDelJugador(partidas(10, "MIDDLE", 52));

        RasgosDePersonaje r = servicio.dePersonaje(1, 103);
        assertThat(r.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(r.fortalezas()).isEmpty();
        assertThat(r.puntosDebiles()).isEmpty();
    }
}
