package com.genlol.api.apex;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.genlol.api.apex.CalculoResumenApex.PartidaJugada;

import org.junit.jupiter.api.Test;

class CalculoResumenApexTest {

    private static PartidaJugada p(String rol, int campeon, long inicio) {
        return new PartidaJugada(420, rol, campeon, inicio);
    }

    /** n partidas del mismo rol y campeón, de la más antigua (inicio 1) a la más reciente. */
    private static List<PartidaJugada> repetir(List<PartidaJugada> destino, int n, String rol, int campeon, long desde) {
        for (int i = 0; i < n; i++) {
            destino.add(p(rol, campeon, desde + i));
        }
        return destino;
    }

    @Test
    void cuentaLosRolesConAlMenosElTreintaPorCientoHastaDosOrdenadosPorCantidad() {
        List<PartidaJugada> partidas = new ArrayList<>();
        repetir(partidas, 3, "TOP", 1, 100);
        repetir(partidas, 5, "JUNGLE", 2, 200);
        repetir(partidas, 2, "MIDDLE", 3, 300);

        ResumenApex resumen = CalculoResumenApex.calcular(partidas, 5);

        assertThat(resumen.partidasAnalizadas()).isEqualTo(10);
        assertThat(resumen.roles()).containsExactly("JUNGLE", "TOP");      // MIDDLE: 20% < 30%
    }

    @Test
    void conTresRolesAlTreintaPorCientoSoloQuedanLosDosMasJugadosYElEmpateLoGanaElMasReciente() {
        List<PartidaJugada> partidas = new ArrayList<>();
        repetir(partidas, 3, "TOP", 1, 100);
        repetir(partidas, 3, "MIDDLE", 2, 300);
        repetir(partidas, 3, "UTILITY", 3, 200);
        partidas.add(p("BOTTOM", 4, 50));

        assertThat(CalculoResumenApex.calcular(partidas, 5).roles()).containsExactly("MIDDLE", "UTILITY");
    }

    @Test
    void laPosicionVaciaODesconocidaNoSumaRolPeroSiCuentaParaLosCampeonesYElDenominador() {
        List<PartidaJugada> partidas = new ArrayList<>();
        repetir(partidas, 4, "", 10, 100);
        repetir(partidas, 1, null, 10, 200);
        repetir(partidas, 1, "Invalid", 10, 300);
        repetir(partidas, 4, "TOP", 20, 400);

        ResumenApex resumen = CalculoResumenApex.calcular(partidas, 5);

        assertThat(resumen.partidasAnalizadas()).isEqualTo(10);
        assertThat(resumen.roles()).containsExactly("TOP");      // 4 de 10 = 40%
        assertThat(resumen.campeones()).containsExactly(10, 20);      // 6 vs 4
    }

    @Test
    void elTopTresDeCampeonesEsDeterministaYElEmpateLoGanaElJugadoMasRecientemente() {
        List<PartidaJugada> partidas = new ArrayList<>();
        repetir(partidas, 2, "TOP", 1, 100);         // último: 101
        repetir(partidas, 2, "TOP", 2, 500);         // último: 501
        repetir(partidas, 2, "TOP", 3, 300);         // último: 301
        repetir(partidas, 2, "TOP", 4, 200);         // último: 201: queda afuera
        repetir(partidas, 1, "TOP", 5, 900);         // el más reciente de todos, pero jugado una vez

        List<Integer> esperado = List.of(2, 3, 4);
        ResumenApex resumen = CalculoResumenApex.calcular(partidas, 5);
        assertThat(resumen.campeones()).containsExactlyElementsOf(esperado);

        // El orden de entrada no cambia el resultado.
        List<PartidaJugada> al_reves = new ArrayList<>(partidas);
        java.util.Collections.reverse(al_reves);
        assertThat(CalculoResumenApex.calcular(al_reves, 5)).isEqualTo(resumen);
    }

    @Test
    void conMenosDeTresCampeonesDevuelveLosQueHay() {
        List<PartidaJugada> partidas = new ArrayList<>();
        repetir(partidas, 4, "TOP", 7, 100);
        repetir(partidas, 2, "TOP", 8, 200);

        assertThat(CalculoResumenApex.calcular(partidas, 5).campeones()).containsExactly(7, 8);
    }

    @Test
    void conMenosDelMinimoOSinPartidasEsInsuficienteYAunAsiConservaLaCantidad() {
        List<PartidaJugada> cuatro = repetir(new ArrayList<>(), 4, "TOP", 1, 100);
        ResumenApex insuficiente = CalculoResumenApex.calcular(cuatro, 5);
        assertThat(insuficiente.roles()).isEmpty();
        assertThat(insuficiente.campeones()).isEmpty();
        assertThat(insuficiente.partidasAnalizadas()).isEqualTo(4);

        ResumenApex vacio = CalculoResumenApex.calcular(List.of(), 5);
        assertThat(vacio).isEqualTo(new ResumenApex(List.of(), List.of(), 0));
    }

    @Test
    void soloContarLasColasSoloDuoYFlexJuntas() {
        List<PartidaJugada> partidas = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            partidas.add(new PartidaJugada(420, "TOP", 1, 100 + i));
            partidas.add(new PartidaJugada(440, "TOP", 1, 200 + i));
        }
        partidas.add(new PartidaJugada(450, "MIDDLE", 9, 300));      // ARAM
        partidas.add(new PartidaJugada(400, "MIDDLE", 9, 301));      // normal
        partidas.add(new PartidaJugada(0, "MIDDLE", 9, 302));

        ResumenApex resumen = CalculoResumenApex.calcular(partidas, 5);

        assertThat(resumen.partidasAnalizadas()).isEqualTo(6);
        assertThat(resumen.roles()).containsExactly("TOP");
        assertThat(resumen.campeones()).containsExactly(1);
    }
}
