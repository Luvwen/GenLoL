package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PlataformaTest {

    @ParameterizedTest
    @CsvSource({
            "la2, AMERICAS, AMERICAS", "na1, AMERICAS, AMERICAS", "br1, AMERICAS, AMERICAS", "la1, AMERICAS, AMERICAS",
            "kr, ASIA, ASIA", "jp1, ASIA, ASIA",
            "euw1, EUROPE, EUROPE", "eun1, EUROPE, EUROPE", "tr1, EUROPE, EUROPE", "ru, EUROPE, EUROPE", "me1, EUROPE, EUROPE",
            "oc1, ASIA, SEA", "sg2, ASIA, SEA", "tw2, ASIA, SEA", "vn2, ASIA, SEA"})
    void cadaRegionVaASuCluster(String codigo, Cluster cuentas, Cluster partidas) {
        Plataforma plataforma = Plataforma.desdeCodigo(codigo).orElseThrow();

        assertThat(plataforma.clusterCuentas()).isEqualTo(cuentas);
        assertThat(plataforma.clusterPartidas()).isEqualTo(partidas);
        assertThat(plataforma.codigo()).isEqualTo(codigo);
    }

    @Test
    void cubreLasQuinceRegionesDelCatalogo() {
        assertThat(Arrays.stream(Plataforma.values()).map(Plataforma::codigo))
                .containsExactlyInAnyOrder("br1", "la1", "la2", "na1", "jp1", "kr", "eun1", "euw1", "me1", "ru",
                        "tr1", "oc1", "sg2", "tw2", "vn2");
    }

    @Test
    void aceptaMayusculasYEspaciosPeroRechazaCualquierOtroValor() {
        assertThat(Plataforma.desdeCodigo(" EUW1 ")).contains(Plataforma.EUW1);
        assertThat(Plataforma.desdeCodigo("evil.com")).isEmpty();
        assertThat(Plataforma.desdeCodigo("americas")).isEmpty();
        assertThat(Plataforma.desdeCodigo(null)).isEmpty();
    }
}
