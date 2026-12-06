package com.genlol.api.observabilidad;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PrivacidadTest {

    @Test
    void elSeudonimoEsEstableCortoYNoContieneElDato() {
        var privacidad = new Privacidad(new byte[32]);
        String ip = privacidad.codigo("203.0.113.7");

        assertThat(ip).hasSize(10).matches("[0-9a-f]+").doesNotContain("203").isEqualTo(privacidad.codigo("203.0.113.7"));
        assertThat(privacidad.codigo("Jugador Uno#LAS")).isNotEqualTo(ip).doesNotContainIgnoringCase("jugador");
        assertThat(privacidad.codigo(null)).isEqualTo("-");
    }

    @Test
    void conOtraClaveElMismoDatoDaOtroCodigo() {
        byte[] otra = new byte[32];
        otra[0] = 1;
        assertThat(new Privacidad(otra).codigo("puuid-abc")).isNotEqualTo(new Privacidad(new byte[32]).codigo("puuid-abc"));
    }
}
