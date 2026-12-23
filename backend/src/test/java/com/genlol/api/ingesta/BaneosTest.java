package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Los baneos de {@code info.teams} (KAN-114): qué es "sin dato" (nula) y qué es "nadie baneó" (vacía). */
class BaneosTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode leer(String json) {
        return JSON.readTree(json);
    }

    private static String equipo(Object... ids) {
        StringBuilder baneos = new StringBuilder();
        for (int i = 0; i < ids.length; i++) {
            baneos.append(i == 0 ? "" : ",").append("{\"championId\":").append(ids[i]).append(",\"pickTurn\":")
                    .append(i + 1).append('}');
        }
        return "{\"teamId\":100,\"bans\":[" + baneos + "]}";
    }

    private static java.util.List<Integer> de(String... equipos) {
        return Baneos.de(leer("[" + String.join(",", equipos) + "]"));
    }

    @Test
    void losDiezBaneosVanSinRepetirElDeLosDosEquiposYSinLosTurnosVacios() {
        // Baneos de una Partida 420 real: los dos equipos banearon al 11.
        assertThat(de(equipo(17, 157, 23, 25, 11), equipo(24, 54, 235, 11, 142)))
                .containsExactly(11, 17, 23, 24, 25, 54, 142, 157, 235);
        assertThat(de(equipo(17, -1, 23, -1, 0), equipo(-1, -1, -1, -1, 999999))).containsExactly(17, 23, 999999);
    }

    @Test
    void sinNingunBaneoQuedaVaciaYNoNula() {
        assertThat(de(equipo(), equipo())).isNotNull().isEmpty();
        assertThat(de(equipo(-1, -1, -1, -1, -1), equipo(-1))).isNotNull().isEmpty();
    }

    @Test
    void loQueFaltaONoCierraQuedaSinDatoEntero() {
        assertThat(Baneos.de(null)).isNull();
        for (String equipos : new String[] {"null", "{}", "\"x\"", "[]", "[" + equipo(1) + "]",
                "[" + equipo(1) + ",{\"teamId\":200}]", "[" + equipo(1) + ",null]",
                "[" + equipo(1) + ",{\"bans\":{}}]", "[" + equipo(1) + ",{\"bans\":[7]}]",
                "[" + equipo(1) + ",{\"bans\":[{}]}]"}) {
            assertThat(Baneos.de(leer(equipos))).as(equipos).isNull();
        }
        for (Object malo : new Object[] {"\"7\"", "7.5", "null", -2, 1_000_000, 99_999_999_999L}) {
            assertThat(de(equipo(1, 2), equipo(3, malo))).as("%s", malo).isNull();
        }
        assertThat(de(equipo(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), equipo())).isNull();
        assertThat(Baneos.de(leer("[" + (equipo() + ",").repeat(16) + equipo() + "]"))).isNull();
    }
}
