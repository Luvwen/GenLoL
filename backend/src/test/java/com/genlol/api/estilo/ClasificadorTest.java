package com.genlol.api.estilo;

import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.estilo.Clasificador.Media;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Reglas de clasificación de los rasgos de estilo (KAN-29). */
class ClasificadorTest {

    /** Media 10 con muestra n. */
    private static Media diez(long n) {
        return new Media(10.0 * n, n);
    }

    private static Map<Rasgo, Media> todasDiez(long n) {
        Map<Rasgo, Media> medias = new EnumMap<>(Rasgo.class);
        for (Rasgo r : Rasgo.values()) {
            medias.put(r, diez(n));
        }
        return medias;
    }

    private static RasgosDeEstilo uno(Rasgo rasgo, double valor) {
        return Clasificador.clasificar(Map.of(rasgo, valor), todasDiez(20));
    }

    private static final RasgosDeEstilo SIN_DESTACADOS =
            new RasgosDeEstilo(RasgosDeEstilo.Estado.CLASIFICADO, List.of(), List.of());

    @Test
    void justoEnMasYMenosTreintaPorCientoEntraYEnVeintinueveConNueveNo() {
        assertThat(uno(Rasgo.CS_10, 13).fortalezas()).extracting(RasgoClasificado::rasgo).containsExactly(Rasgo.CS_10);
        assertThat(uno(Rasgo.CS_10, 7).puntosDebiles()).extracting(RasgoClasificado::rasgo).containsExactly(Rasgo.CS_10);
        assertThat(uno(Rasgo.CS_10, 12.99)).isEqualTo(SIN_DESTACADOS);
        assertThat(uno(Rasgo.CS_10, 7.01)).isEqualTo(SIN_DESTACADOS);
    }

    @Test
    void comoMuchoTresPorLadoOrdenadosDeMayorAMenorDiferencia() {
        Map<Rasgo, Double> valores = new EnumMap<>(Map.of(
                Rasgo.CS_10, 14.0, Rasgo.PRESION_TEMPRANA, 20.0, Rasgo.VISION_COLOCADA, 16.0,
                Rasgo.VISION_NEGADA, 13.5, Rasgo.PARTICIPACION_KILLS, 18.0));

        RasgosDeEstilo r = Clasificador.clasificar(valores, todasDiez(20));

        assertThat(r.fortalezas()).extracting(RasgoClasificado::rasgo)
                .containsExactly(Rasgo.PRESION_TEMPRANA, Rasgo.PARTICIPACION_KILLS, Rasgo.VISION_COLOCADA);
        assertThat(r.fortalezas().getFirst().diferenciaPorcentual()).isEqualTo(100.0);
    }

    @Test
    void ningunRasgoApareceEnLosDosLados() {
        Map<Rasgo, Double> valores = new EnumMap<>(Rasgo.class);
        for (Rasgo rasgo : Rasgo.values()) {
            valores.put(rasgo, rasgo.ordinal() % 2 == 0 ? 20.0 : 2.0);
        }
        RasgosDeEstilo r = Clasificador.clasificar(valores, todasDiez(20));

        assertThat(r.fortalezas()).extracting(RasgoClasificado::rasgo)
                .doesNotContainAnyElementsOf(r.puntosDebiles().stream().map(RasgoClasificado::rasgo).toList());
        assertThat(r.fortalezas()).hasSizeLessThanOrEqualTo(3);
        assertThat(r.puntosDebiles()).hasSizeLessThanOrEqualTo(3);
    }

    @Test
    void conNuevePartidasNoClasificaYConDiezSi() {
        assertThat(Clasificador.clasificar(Map.of(Rasgo.CS_10, 20.0), Map.of(Rasgo.CS_10, diez(9))))
                .isEqualTo(RasgosDeEstilo.NINGUNO);
        RasgosDeEstilo con10 = Clasificador.clasificar(Map.of(Rasgo.CS_10, 20.0), Map.of(Rasgo.CS_10, diez(10)));
        assertThat(con10.fortalezas()).singleElement().satisfies(f -> {
            assertThat(f.valor()).isEqualTo(20.0);
            assertThat(f.media()).isEqualTo(10.0);
            assertThat(f.diferenciaPorcentual()).isEqualTo(100.0);
            assertThat(f.muestra()).isEqualTo(10);
        });
    }

    @Test
    void unaMediaCeroOMenorQueLaMinimaSeOmiteSinNaN() {
        assertThat(Clasificador.clasificar(Map.of(Rasgo.KILLS_BAJO_TORRE, 0.5),
                Map.of(Rasgo.KILLS_BAJO_TORRE, new Media(0, 30)))).isEqualTo(RasgosDeEstilo.NINGUNO);
        // 0,001 por minuto de media: menor que la mínima del rasgo (0,005).
        assertThat(Clasificador.clasificar(Map.of(Rasgo.KILLS_BAJO_TORRE, 0.5),
                Map.of(Rasgo.KILLS_BAJO_TORRE, new Media(0.03, 30)))).isEqualTo(RasgosDeEstilo.NINGUNO);
    }

    @Test
    void unValorNuloOSinMediaNoSeClasifica() {
        Map<Rasgo, Double> valores = new EnumMap<>(Rasgo.class);
        valores.put(Rasgo.CS_10, null);
        valores.put(Rasgo.PRESION_TEMPRANA, 20.0);
        assertThat(Clasificador.clasificar(valores, Map.of(Rasgo.CS_10, diez(20)))).isEqualTo(RasgosDeEstilo.NINGUNO);
    }

    @Test
    void enMuerePocoMenosMuertesQueLaMediaEsFortaleza() {
        RasgosDeEstilo pocas = uno(Rasgo.MUERTES, 5);
        assertThat(pocas.fortalezas()).singleElement().satisfies(f -> assertThat(f.diferenciaPorcentual()).isEqualTo(50.0));
        assertThat(uno(Rasgo.MUERTES, 15).puntosDebiles()).extracting(RasgoClasificado::rasgo).containsExactly(Rasgo.MUERTES);
    }

    @Test
    void unJugadorParejoQuedaSinRasgos() {
        Map<Rasgo, Double> valores = new EnumMap<>(Rasgo.class);
        for (Rasgo rasgo : Rasgo.values()) {
            valores.put(rasgo, 11.0);
        }
        // Comparable pero sin diferencias de ±30 %: clasificado, sin rasgos destacados (no "sin datos").
        assertThat(Clasificador.clasificar(valores, todasDiez(50))).isEqualTo(SIN_DESTACADOS);
    }

    @Test
    void aIgualDiferenciaDesempataElOrdenDelRasgo() {
        Map<Rasgo, Double> valores = new EnumMap<>(Rasgo.class);
        for (Rasgo rasgo : Rasgo.values()) {
            valores.put(rasgo, rasgo == Rasgo.MUERTES ? 5.0 : 15.0);   // todos +50 %
        }
        assertThat(Clasificador.clasificar(valores, todasDiez(20)).fortalezas()).extracting(RasgoClasificado::rasgo)
                .containsExactly(Rasgo.CS_10, Rasgo.PRESION_TEMPRANA, Rasgo.VISION_COLOCADA);
    }
}
