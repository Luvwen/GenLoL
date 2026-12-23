package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.genlol.api.campeones.Categoria.Letra;
import com.genlol.api.campeones.Categoria.Motivo;
import com.genlol.api.modelo.Rol;

import org.junit.jupiter.api.Test;

/** La fórmula del ADR 0009. Los campeones van del 1 en adelante y juegan todos TOP. */
class CategoriaTest {

    private static final int CON_BANEOS = 100;

    private final Map<Integer, Map<Rol, Conteo>> elegidos = new LinkedHashMap<>();
    private final Map<Integer, Integer> baneados = new HashMap<>();

    private void campeon(int id, int partidas, int victorias, int baneos) {
        elegidos.put(id, Map.of(Rol.TOP, new Conteo(partidas, victorias)));
        baneados.put(id, baneos);
    }

    private Categoria de(int id, int conDato) {
        return Categoria.de(id, Rol.TOP, Universo.sinTier(5_000, elegidos, conDato, baneados));
    }

    private static BigDecimal puntos(String valor) {
        return new BigDecimal(valor);
    }

    /** 11 campeones: con 10 rivales, cada puesto vale 10 puntos de percentil. En las tres métricas gana el id mayor. */
    private void once() {
        for (int id = 1; id <= 11; id++) {
            campeon(id, 100 + id, 40 + 2 * id, id);
        }
    }

    @Test
    void elPuntajePonderaLosTresPercentiles() {
        once();
        assertThat(de(11, CON_BANEOS)).isEqualTo(new Categoria(Letra.S, puntos("100.0"), 11, true, null));
        assertThat(de(1, CON_BANEOS)).isEqualTo(new Categoria(Letra.D, puntos("0.0"), 11, true, null));
        assertThat(de(6, CON_BANEOS)).isEqualTo(new Categoria(Letra.B, puntos("50.0"), 11, true, null));

        // El ejemplo del ADR: percentiles 90, 70 y 60 dan 45 + 21 + 12.
        List<Integer> partidas = List.of(30, 31, 32, 33, 34, 35, 36, 38, 39, 40);
        for (int id = 1; id <= 10; id++) {
            campeon(id, partidas.get(id - 1), id == 10 ? 40 : 5, id <= 6 ? 1 : 9);
        }
        campeon(11, 37, 30, 5);
        assertThat(de(11, CON_BANEOS)).isEqualTo(new Categoria(Letra.A, puntos("78.0"), 11, true, null));
    }

    @Test
    void elPuntajeSubeConCadaMetricaAIgualdadDelResto() {
        once();
        BigDecimal base = de(6, CON_BANEOS).puntaje();
        campeon(6, 106, 80, 6);
        assertThat(de(6, CON_BANEOS).puntaje()).isEqualTo(puntos("75.0")).isGreaterThan(base);      // + 50 x 0,50
        campeon(6, 400, 196, 6);
        BigDecimal conMasPartidas = de(6, CON_BANEOS).puntaje();
        campeon(6, 400, 196, 50);
        assertThat(de(6, CON_BANEOS).puntaje()).isEqualTo(conMasPartidas.add(puntos("10.0")));      // + 50 x 0,20
        campeon(6, 106, 52, 6);
        campeon(12, 106, 52, 6);                        // un empate exacto en todo no mueve del medio
        assertThat(de(6, CON_BANEOS).puntaje()).isEqualTo(de(12, CON_BANEOS).puntaje());
    }

    @Test
    void cadaCorteEntraEnSuLetra() {
        String[][] casos = {{"100.0", "S"}, {"80.0", "S"}, {"79.9", "A"}, {"65.0", "A"}, {"64.9", "B"}, {"45.0", "B"},
                {"44.9", "C"}, {"30.0", "C"}, {"29.9", "D"}, {"0.0", "D"}};
        for (String[] caso : casos) {
            assertThat(Letra.de(puntos(caso[0]))).as(caso[0]).isEqualTo(Letra.valueOf(caso[1]));
        }
    }

    @Test
    void con19PartidasNoHayCategoriaYCon20EntraYLosDeMenosNoSeComparan() {
        once();
        campeon(20, 19, 19, 90);
        assertThat(de(20, CON_BANEOS)).isEqualTo(new Categoria(null, null, 11, true, Motivo.MUESTRA_INSUFICIENTE));
        assertThat(de(11, CON_BANEOS).puntaje()).isEqualTo(puntos("100.0"));       // el 20 no cuenta como rival
        campeon(20, 20, 20, 90);
        assertThat(de(20, CON_BANEOS).campeonesComparados()).isEqualTo(12);
        assertThat(de(20, CON_BANEOS).letra()).isNotNull();

        assertThat(de(999, CON_BANEOS).motivo()).isEqualTo(Motivo.MUESTRA_INSUFICIENTE);
        assertThat(Categoria.de(1, null, Universo.sinTier(0, Map.of(), 0, Map.of())))
                .isEqualTo(new Categoria(null, null, 0, false, Motivo.MUESTRA_INSUFICIENTE));
    }

    @Test
    void con9ComparablesNoHayCategoriaYCon10SiAunqueSeanTodosIguales() {
        for (int id = 1; id <= 9; id++) {
            campeon(id, 50, 25, 3);
        }
        assertThat(de(1, CON_BANEOS)).isEqualTo(new Categoria(null, null, 9, true, Motivo.POCOS_COMPARABLES));
        campeon(10, 50, 25, 3);
        for (int id = 1; id <= 10; id++) {
            assertThat(de(id, CON_BANEOS)).isEqualTo(new Categoria(Letra.B, puntos("50.0"), 10, true, null));
        }
    }

    @Test
    void losEmpatesValenLoMismoYElOrdenDeEntradaNoImporta() {
        once();
        campeon(3, 60, 30, 5);
        campeon(4, 200, 100, 5);                        // el mismo winrate ajustado (50 %) con otras cantidades
        campeon(5, 60, 30, 5);
        assertThat(de(3, CON_BANEOS)).isEqualTo(de(5, CON_BANEOS));
        List<Categoria> antes = elegidos.keySet().stream().sorted().map(id -> de(id, CON_BANEOS)).toList();

        List<Integer> ids = new ArrayList<>(elegidos.keySet());
        Collections.reverse(ids);
        Map<Integer, Map<Rol, Conteo>> alReves = new LinkedHashMap<>();
        ids.forEach(id -> alReves.put(id, elegidos.get(id)));
        assertThat(ids.stream().sorted().map(id -> Categoria.de(id, Rol.TOP,
                Universo.sinTier(5_000, alReves, CON_BANEOS, baneados))).toList()).isEqualTo(antes);
    }

    @Test
    void sinBanRateSoloPesanWinrateYPickRate() {
        once();
        campeon(6, 106, 100, 0);                        // winrate 100, pick rate 50, ban rate 0
        assertThat(de(6, 100)).isEqualTo(new Categoria(Letra.A, puntos("65.0"), 11, true, null));
        assertThat(de(6, 99)).isEqualTo(new Categoria(Letra.S, puntos("81.3"), 11, false, null));       // 62,5 + 18,75
        assertThat(Categoria.de(6, Rol.TOP, Universo.conTier(5_000, elegidos)))
                .isEqualTo(new Categoria(Letra.S, puntos("81.3"), 11, false, null));
    }
}
