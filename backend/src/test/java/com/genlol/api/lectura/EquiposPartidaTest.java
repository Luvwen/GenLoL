package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class EquiposPartidaTest {

    private static Respuestas.Participante jugador(int equipo, boolean gano, int kills) {
        return new Respuestas.Participante("N", "T", equipo, "TOP", 1, gano, false, kills, 1, 1, 100, 9000, 10000, 20,
                2000, null, null, EstadoNota.COLA_NO_EVALUABLE, List.of(), null, Collections.nCopies(7, null), null,
                null, null, null, null, false, null, null, null, null, null, null, 0, null);
    }

    private static List<Respuestas.Participante> diez() {
        List<Respuestas.Participante> lista = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            lista.add(jugador(i < 5 ? 200 : 100, i < 5, i));      // el 200 primero: el resultado sale ordenado
        }
        return lista;
    }

    @Test
    void sumaLasKillsYTomaElResultadoDeLosParticipantesDeCadaEquipo() {
        assertThat(EquiposPartida.armar(diez(), Map.of())).extracting(Respuestas.Equipo::equipo,
                Respuestas.Equipo::gano, Respuestas.Equipo::asesinatos)
                .containsExactly(tuple(100, false, 5 + 6 + 7 + 8 + 9), tuple(200, true, 0 + 1 + 2 + 3 + 4));
    }

    @Test
    void sumaElOroDeCadaEquipo() {
        assertThat(EquiposPartida.armar(diez(), Map.of())).extracting(Respuestas.Equipo::oro)
                .containsExactly(5 * 9000, 5 * 9000);
    }

    @Test
    void agregaLosObjetivosGuardadosYSinTeamsQuedanNulos() {
        var equipos = EquiposPartida.armar(diez(), Map.of(100, new EquiposPartida.Objetivos(8, 1, 3, 1, 1)));

        assertThat(equipos.get(0)).isEqualTo(new Respuestas.Equipo(100, false, 35, 45000, 8, 1, 3, 1, 1));
        assertThat(equipos.get(1)).isEqualTo(new Respuestas.Equipo(200, true, 10, 45000, null, null, null, null, null));
        assertThat(EquiposPartida.armar(List.of(), Map.of())).isEmpty();
    }
}
