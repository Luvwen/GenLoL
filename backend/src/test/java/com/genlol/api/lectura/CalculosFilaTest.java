package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class CalculosFilaTest {

    @Test
    void csPorMinutoConUnDecimalYSinDividirPorCero() {
        assertThat(CalculosFila.csPorMinuto(180, 1800)).isEqualByComparingTo("6.0");
        assertThat(CalculosFila.csPorMinuto(215, 1835)).isEqualByComparingTo("7.0");   // 7,03
        assertThat(CalculosFila.csPorMinuto(0, 1800)).isEqualByComparingTo("0.0");
        assertThat(CalculosFila.csPorMinuto(50, 0)).isNull();
    }

    @Test
    void participacionEnKillsEnPorcentajeConTopeYSinKillsDelEquipo() {
        assertThat(CalculosFila.participacionKills(5, 7, 20)).isEqualByComparingTo("60.0");
        assertThat(CalculosFila.participacionKills(1, 0, 3)).isEqualByComparingTo("33.3");
        assertThat(CalculosFila.participacionKills(10, 15, 20)).isEqualByComparingTo(new BigDecimal("100.0"));
        assertThat(CalculosFila.participacionKills(0, 0, 0)).isNull();
    }
}
