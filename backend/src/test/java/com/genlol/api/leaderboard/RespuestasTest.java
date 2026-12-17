package com.genlol.api.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import com.genlol.api.apex.EntradaApex;
import com.genlol.api.apex.FilaLeaderboard;
import com.genlol.api.apex.LeaderboardApex;
import com.genlol.api.apex.PosicionApex;
import com.genlol.api.riot.ColaApex;

import org.junit.jupiter.api.Test;

class RespuestasTest {

    private static EntradaApex entrada(String tier, int lp, int victorias, int derrotas) {
        return new EntradaApex(tier, lp, null, victorias, derrotas, false, false, false, false);
    }

    @Test
    void calculaElWinrateEntero() {
        assertThat(Respuestas.cola(entrada("MASTER", 1, 2, 1)).winrate()).isEqualTo(67);
        assertThat(Respuestas.cola(entrada("MASTER", 1, 1, 2)).winrate()).isEqualTo(33);
        assertThat(Respuestas.cola(entrada("MASTER", 1, 0, 0)).winrate()).isZero();
        assertThat(Respuestas.cola(null)).isNull();
    }

    @Test
    void laColaPedidaDaElPrimerNivelYLaOtraQuedaNulaSiFalta() {
        var fila = new FilaLeaderboard("la2", entrada("CHALLENGER", 900, 30, 10), null, "Faker", "KR1", 5);
        var datos = new LeaderboardApex(1, Instant.parse("2026-12-16T12:00:00Z"), List.of(new PosicionApex(1, fila)));

        var respuesta = Respuestas.de(ColaApex.FLEX, "la2", 0, datos);

        var jugador = respuesta.jugadores().get(0);
        assertThat(jugador.tier()).isEqualTo("CHALLENGER");
        assertThat(jugador.ligaPuntos()).isEqualTo(900);
        assertThat(jugador.flex().winrate()).isEqualTo(75);
        assertThat(jugador.solo()).isNull();
        assertThat(respuesta.cola()).isEqualTo("flex");
        assertThat(respuesta.tamano()).isEqualTo(100);
        assertThat(respuesta.totalPaginas()).isEqualTo(1);
    }

    @Test
    void devuelveLosRolesYCampeonesDelResumenSinPuuid() throws Exception {
        var fila = new FilaLeaderboard("la2", entrada("CHALLENGER", 900, 30, 10), null, "Faker", "KR1", 5,
                List.of("MIDDLE", "TOP"), List.of(157, 238, 7));
        var vacia = new FilaLeaderboard("la2", entrada("MASTER", 10, 1, 1), null, null, null, null);
        var datos = new LeaderboardApex(2, null, List.of(new PosicionApex(1, fila), new PosicionApex(2, vacia)));

        var respuesta = Respuestas.de(ColaApex.SOLO, null, 0, datos);

        assertThat(respuesta.jugadores().get(0).roles()).containsExactly("MIDDLE", "TOP");
        assertThat(respuesta.jugadores().get(0).campeones()).containsExactly("157", "238", "7");
        assertThat(respuesta.jugadores().get(1).roles()).isEmpty();
        assertThat(respuesta.jugadores().get(1).campeones()).isEmpty();
        String json = tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(respuesta);
        assertThat(json).doesNotContain("puuid").contains("\"roles\":[\"MIDDLE\",\"TOP\"]");
    }
}
