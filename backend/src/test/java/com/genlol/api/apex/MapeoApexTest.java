package com.genlol.api.apex;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import com.genlol.api.riot.EntradaApexRiot;
import com.genlol.api.riot.LigaApexRiot;
import com.genlol.api.riot.TierApex;

import org.junit.jupiter.api.Test;

class MapeoApexTest {

    private static EntradaApexRiot entrada(String puuid, int lp) {
        return new EntradaApexRiot(puuid, lp, "I", 10, 5, true, false, null, true);
    }

    private static LigaApexRiot liga(TierApex tier, EntradaApexRiot... entradas) {
        return new LigaApexRiot(tier.name(), "RANKED_SOLO_5x5", List.of(entradas));
    }

    @Test
    void unePorPuuidChallengerGrandmasterYMaster() {
        var filas = MapeoApex.unir(Map.of(
                TierApex.CHALLENGER, liga(TierApex.CHALLENGER, entrada("c1", 900)),
                TierApex.GRANDMASTER, liga(TierApex.GRANDMASTER, entrada("g1", 600), entrada("g2", 550)),
                TierApex.MASTER, liga(TierApex.MASTER, entrada("m1", 100))));

        assertThat(filas).extracting(FilaApex::puuid).containsExactlyInAnyOrder("c1", "g1", "g2", "m1");
        FilaApex m1 = filas.stream().filter(f -> f.puuid().equals("m1")).findFirst().orElseThrow();
        assertThat(m1.entrada()).isEqualTo(new EntradaApex("MASTER", 100, "I", 10, 5, true, false, false, true));
    }

    @Test
    void conUnPuuidEnDosTiersSeQuedaConElMasAlto() {
        var filas = MapeoApex.unir(Map.of(
                TierApex.GRANDMASTER, liga(TierApex.GRANDMASTER, entrada("dup", 700)),
                TierApex.MASTER, liga(TierApex.MASTER, entrada("dup", 800))));

        assertThat(filas).singleElement().satisfies(f -> {
            assertThat(f.entrada().tier()).isEqualTo("GRANDMASTER");
            assertThat(f.entrada().ligaPuntos()).isEqualTo(700);
        });
    }

    @Test
    void descartaLasEntradasInvalidasYNormalizaLaDivision() {
        var filas = MapeoApex.unir(Map.of(TierApex.MASTER, liga(TierApex.MASTER,
                new EntradaApexRiot(null, 1, "I", 1, 1, false, false, false, false),
                new EntradaApexRiot("con espacio", 1, "I", 1, 1, false, false, false, false),
                new EntradaApexRiot("sin-lp", null, "I", 1, 1, false, false, false, false),
                new EntradaApexRiot("negativo", 5, "I", -1, 1, false, false, false, false),
                new EntradaApexRiot("ok", 5, "X", 1, 1, null, null, null, null))));

        assertThat(filas).singleElement().satisfies(f -> {
            assertThat(f.puuid()).isEqualTo("ok");
            assertThat(f.entrada().division()).isNull();
            assertThat(f.entrada().veterano()).isFalse();
        });
    }
}
