package com.genlol.api.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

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

    @Test
    void aceptaRolesEnCualquierCapitalizacionYCampeonesDelUnoAlLimite() {
        assertThat(LeaderboardController.rol(null)).isNull();
        assertThat(LeaderboardController.rol("top")).isEqualTo("TOP");
        assertThat(LeaderboardController.rol("Utility")).isEqualTo("UTILITY");
        assertThat(LeaderboardController.rol("JUNGLE")).isEqualTo("JUNGLE");
        assertThat(LeaderboardController.campeon(null)).isNull();
        assertThat(LeaderboardController.campeon("157")).isEqualTo(157);
        assertThat(LeaderboardController.campeon("1")).isEqualTo(1);
        assertThat(LeaderboardController.campeon("10000")).isEqualTo(10000);
    }

    @Test
    void rechazaRolesYCampeonesInvalidosSinEcoDelValor() {
        for (String rol : List.of("", "support", "top,jungle", "TOP,TOP", "top%27", "' OR 1=1 --")) {
            assertThatThrownBy(() -> LeaderboardController.rol(rol)).as(rol)
                    .isInstanceOf(ParametroInvalidoException.class).message()
                    .doesNotContain(rol.isEmpty() ? "\u0000" : rol);
        }
        for (String campeon : List.of("", "abc", "0", "-1", "+5", "1.5", "1,2", " 7", "10001", "99999999999999999999",
                "1".repeat(500), "\u0663", "7; DROP TABLE apex_resumen")) {
            assertThatThrownBy(() -> LeaderboardController.campeon(campeon)).as(campeon)
                    .isInstanceOf(ParametroInvalidoException.class).message()
                    .doesNotContain(campeon.length() > 5 ? campeon : "\u0000");   // los cortos pueden coincidir con 1..10000
        }
    }
}
