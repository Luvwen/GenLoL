package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.genlol.api.web.ParametroInvalidoException;

import org.junit.jupiter.api.Test;

class FiltrosHistorialTest {

    @Test
    void sinValoresNoFiltraYConValoresLosCombina() {
        assertThat(FiltrosHistorial.de(null, "", null)).isEqualTo(FiltrosHistorial.NINGUNO);
        assertThat(FiltrosHistorial.de("440", "103", "MIDDLE")).isEqualTo(new FiltrosHistorial(440, 103, "MIDDLE"));
    }

    @Test
    void rechazaValoresFueraDeLasListasCerradas() {
        for (String[] invalido : new String[][] {{"';DROP", null, null}, {"830", null, null}, {null, "-1", null},
                {null, "0", null}, {null, "1234567", null}, {null, "1e3", null}, {null, null, "XX"},
                {null, null, "middle"}, {null, null, "TOP;"}}) {
            assertThatThrownBy(() -> FiltrosHistorial.de(invalido[0], invalido[1], invalido[2]))
                    .isInstanceOf(ParametroInvalidoException.class);
        }
    }
}
