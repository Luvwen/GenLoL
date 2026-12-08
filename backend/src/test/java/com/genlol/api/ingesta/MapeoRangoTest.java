package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import com.genlol.api.riot.RangoRiot;

import org.junit.jupiter.api.Test;

class MapeoRangoTest {

    @Test
    void traduceSoloDuoYFlexASusColas() {
        List<RangoImportado> rangos = MapeoRango.mapear(List.of(
                new RangoRiot("RANKED_SOLO_5x5", "GOLD", "II", 45, 30, 25),
                new RangoRiot("RANKED_FLEX_SR", "EMERALD", "IV", 0, 3, 7)));

        assertThat(rangos).containsExactly(new RangoImportado(420, "GOLD", "II", 45, 30, 25),
                new RangoImportado(440, "EMERALD", "IV", 0, 3, 7));
    }

    @Test
    void ignoraColasDesconocidasYRepetidas() {
        assertThat(MapeoRango.mapear(List.of(
                new RangoRiot("RANKED_TFT", "GOLD", "I", 10, 1, 1),
                new RangoRiot("CHERRY", "GOLD", "I", 10, 1, 1),
                new RangoRiot("RANKED_SOLO_5x5", "SILVER", "I", 10, 1, 1),
                new RangoRiot("RANKED_SOLO_5x5", "GOLD", "I", 10, 1, 1))))
                .containsExactly(new RangoImportado(420, "SILVER", "I", 10, 1, 1));
    }

    @Test
    void deMaestroParaArribaNoHayDivision() {
        assertThat(MapeoRango.mapear(List.of(new RangoRiot("RANKED_SOLO_5x5", "CHALLENGER", "I", 1500, 300, 200))))
                .containsExactly(new RangoImportado(420, "CHALLENGER", null, 1500, 300, 200));
    }

    @Test
    void descartaEntradasInvalidasSinPerderLasDemas() {
        RangoRiot buena = new RangoRiot("RANKED_FLEX_SR", "BRONZE", "III", 12, 2, 2);

        for (RangoRiot mala : List.of(
                new RangoRiot("RANKED_SOLO_5x5", "gold", "II", 1, 1, 1),        // tier fuera de la lista
                new RangoRiot("RANKED_SOLO_5x5", "GOLD", "V", 1, 1, 1),         // división inválida
                new RangoRiot("RANKED_SOLO_5x5", "GOLD", null, 1, 1, 1),        // sin división
                new RangoRiot(null, "GOLD", "I", 1, 1, 1),                      // sin cola
                new RangoRiot("RANKED_SOLO_5x5", null, "I", 1, 1, 1),           // sin tier
                new RangoRiot("RANKED_SOLO_5x5", "GOLD", "I", -1, 1, 1),        // LP negativo
                new RangoRiot("RANKED_SOLO_5x5", "GOLD", "I", 1, null, 1),      // sin victorias
                new RangoRiot("RANKED_SOLO_5x5", "GOLD", "I", 1, 1, 200_000)))  // fuera de tope
        {
            assertThat(MapeoRango.mapear(List.of(mala, buena))).as(mala.toString())
                    .containsExactly(new RangoImportado(440, "BRONZE", "III", 12, 2, 2));
        }
        assertThat(MapeoRango.mapear(null)).isEmpty();
        assertThat(MapeoRango.mapear(Arrays.asList((RangoRiot) null))).isEmpty();
    }
}
