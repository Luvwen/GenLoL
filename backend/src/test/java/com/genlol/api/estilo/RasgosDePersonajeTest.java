package com.genlol.api.estilo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.genlol.api.estilo.Clasificador.Media;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Agregación de los rasgos de un jugador con un personaje (KAN-32), sin base de datos. */
class RasgosDePersonajeTest {

    private final MediasRepositorio repositorio = mock(MediasRepositorio.class);
    private final RasgosService servicio = new RasgosService(repositorio);

    private static MediasRepositorio.Participante partida(Map<Rasgo, Double> valores) {
        return new MediasRepositorio.Participante(103, "MIDDLE", true, valores);
    }

    private static List<MediasRepositorio.Participante> partidas(int n, double cs) {
        List<MediasRepositorio.Participante> lista = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            lista.add(partida(Map.of(Rasgo.CS_10, cs)));
        }
        return lista;
    }

    /** Media 50 de CS a los 10 con 40 Partidas. */
    private void mediaCs50() {
        Map<Rasgo, Media> medias = new EnumMap<>(Rasgo.class);
        medias.put(Rasgo.CS_10, new Media(50.0 * 40, 40));
        when(repositorio.medias(103, "MIDDLE")).thenReturn(medias);
    }

    @Test
    void conCuatroPartidasNoAlcanzaYConCincoSi() {
        mediaCs50();
        when(repositorio.ultimasDelPersonaje(1, 103, 20)).thenReturn(partidas(4, 80));
        assertThat(servicio.dePersonaje(1, 103)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
        verify(repositorio, never()).medias(anyInt(), anyString());

        when(repositorio.ultimasDelPersonaje(1, 103, 20)).thenReturn(partidas(5, 80));
        RasgosDePersonaje r = servicio.dePersonaje(1, 103);
        assertThat(r.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(r.rol()).isEqualTo("MIDDLE");
        assertThat(r.partidasUsadas()).isEqualTo(5);
        assertThat(r.fortalezas()).singleElement().satisfies(f -> {
            assertThat(f.rasgo()).isEqualTo(Rasgo.CS_10);
            assertThat(f.diferenciaPorcentual()).isEqualTo(60.0);
        });
    }

    @Test
    void elValorEsElPromedioSimpleDeLasPartidas() {
        mediaCs50();
        List<MediasRepositorio.Participante> lista = new ArrayList<>(partidas(4, 60));
        lista.add(partida(Map.of(Rasgo.CS_10, 100.0)));   // (4 × 60 + 100) / 5 = 68 → +36 %
        when(repositorio.ultimasDelPersonaje(1, 103, 20)).thenReturn(lista);

        assertThat(servicio.dePersonaje(1, 103).fortalezas()).singleElement()
                .satisfies(f -> assertThat(f.valor()).isEqualTo(68.0));
    }

    @Test
    void unRasgoConMenosDeCincoValoresNoCuenta() {
        Map<Rasgo, Media> medias = new EnumMap<>(Rasgo.class);
        medias.put(Rasgo.CS_10, new Media(50.0 * 40, 40));
        medias.put(Rasgo.VISION_COLOCADA, new Media(1.0 * 40, 40));
        when(repositorio.medias(103, "MIDDLE")).thenReturn(medias);
        List<MediasRepositorio.Participante> lista = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Map<Rasgo, Double> valores = new EnumMap<>(Rasgo.class);
            valores.put(Rasgo.CS_10, 80.0);
            if (i < 4) {
                valores.put(Rasgo.VISION_COLOCADA, 3.0);   // solo 4 Partidas con visión: no alcanza
            }
            lista.add(partida(valores));
        }
        when(repositorio.ultimasDelPersonaje(1, 103, 20)).thenReturn(lista);

        assertThat(servicio.dePersonaje(1, 103).fortalezas()).extracting(RasgoClasificado::rasgo)
                .containsExactly(Rasgo.CS_10);
    }

    @Test
    void lasNoClasificablesNoCuentanParaElMinimo() {
        mediaCs50();
        List<MediasRepositorio.Participante> lista = new ArrayList<>(partidas(4, 80));
        lista.add(new MediasRepositorio.Participante(103, "MIDDLE", false, Map.of(Rasgo.CS_10, 80.0)));
        lista.add(partida(Map.of()));   // sin valores (anterior a V8)
        when(repositorio.ultimasDelPersonaje(1, 103, 20)).thenReturn(lista);

        assertThat(servicio.dePersonaje(1, 103)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
    }

    @Test
    void sinMediaConMuestraNoHayConQueCompararYEsInsuficiente() {
        when(repositorio.medias(103, "MIDDLE")).thenReturn(Map.of(Rasgo.CS_10, new Media(50.0 * 9, 9)));
        when(repositorio.ultimasDelPersonaje(1, 103, 20)).thenReturn(partidas(8, 80));

        assertThat(servicio.dePersonaje(1, 103)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
    }

    @Test
    void parejoConLaMediaQuedaOkSinRasgosDestacados() {
        mediaCs50();
        when(repositorio.ultimasDelPersonaje(1, 103, 20)).thenReturn(partidas(10, 52));

        RasgosDePersonaje r = servicio.dePersonaje(1, 103);
        assertThat(r.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(r.fortalezas()).isEmpty();
        assertThat(r.puntosDebiles()).isEmpty();
    }
}
