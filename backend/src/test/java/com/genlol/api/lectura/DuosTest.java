package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DuosTest {

    private static Duos.Jugador j(long partida, long perfil, int equipo) {
        return new Duos.Jugador(partida, perfil, equipo);
    }

    @Test
    void dosDelMismoEquipoQueJugaronJuntosDosOMasPartidasSonDuo() {
        var jugadores = List.of(j(1, 10, 100), j(1, 11, 100), j(1, 12, 100));

        assertThat(Duos.marcar(jugadores, Map.of(Duos.Par.de(11, 10), 2))).containsExactlyInAnyOrder(j(1, 10, 100), j(1, 11, 100));
    }

    @Test
    void conUnaSolaPartidaJuntosNoSonDuo() {
        assertThat(Duos.marcar(List.of(j(1, 10, 100), j(1, 11, 100)), Map.of(Duos.Par.de(10, 11), 1))).isEmpty();
    }

    @Test
    void enEquiposDistintosNoSonDuoAunqueHayanCoincidido() {
        assertThat(Duos.marcar(List.of(j(1, 10, 100), j(1, 11, 200)), Map.of(Duos.Par.de(10, 11), 5))).isEmpty();
    }

    @Test
    void variosDuosEnLaMismaPartidaYPorPartida() {
        var jugadores = List.of(j(1, 10, 100), j(1, 11, 100), j(1, 20, 200), j(1, 21, 200), j(1, 22, 200),
                j(2, 10, 100), j(2, 30, 100));
        var juntos = Map.of(Duos.Par.de(10, 11), 3, Duos.Par.de(20, 22), 2, Duos.Par.de(10, 30), 1);

        assertThat(Duos.marcar(jugadores, juntos)).containsExactlyInAnyOrder(
                j(1, 10, 100), j(1, 11, 100), j(1, 20, 200), j(1, 22, 200));
    }
}
