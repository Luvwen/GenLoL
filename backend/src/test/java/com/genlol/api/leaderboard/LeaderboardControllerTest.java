package com.genlol.api.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.web.ParametroInvalidoException;

import org.junit.jupiter.api.Test;

class LeaderboardControllerTest {

    @Test
    void aceptaColasYRegionesValidasSinDistinguirMayusculas() {
        assertThat(LeaderboardController.cola("SOLO")).isEqualTo(ColaApex.SOLO);
        assertThat(LeaderboardController.cola("Flex")).isEqualTo(ColaApex.FLEX);
        assertThat(LeaderboardController.region("LA2")).contains(Plataforma.LA2);
        assertThat(LeaderboardController.region(null)).isEmpty();
        LeaderboardController.validarPagina(0);
        LeaderboardController.validarPagina(999);
    }

    @Test
    void rechazaParametrosInvalidosSinEcoDelValor() {
        assertThatThrownBy(() -> LeaderboardController.cola("ranked")).isInstanceOf(ParametroInvalidoException.class)
                .message().doesNotContain("ranked");
        assertThatThrownBy(() -> LeaderboardController.region("euw1")).isInstanceOf(ParametroInvalidoException.class)
                .message().doesNotContain("euw1");
        assertThatThrownBy(() -> LeaderboardController.region("kr")).isInstanceOf(ParametroInvalidoException.class);
        assertThatThrownBy(() -> LeaderboardController.validarPagina(-1)).isInstanceOf(ParametroInvalidoException.class);
        assertThatThrownBy(() -> LeaderboardController.validarPagina(1000)).isInstanceOf(ParametroInvalidoException.class);
    }
}
