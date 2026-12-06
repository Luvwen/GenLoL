package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

class LimitadorDeTasaTest {

    private final RelojFalso reloj = new RelojFalso();
    private final LimitadorDeTasa limitador = new LimitadorDeTasa(List.of(
            new RiotClienteProperties.Limite(20, Duration.ofSeconds(1)),
            new RiotClienteProperties.Limite(100, Duration.ofSeconds(120))), Duration.ofSeconds(130), reloj, reloj);

    @Test
    void dejaPasarVeintePorSegundoYFrenaLaSiguiente() {
        for (int i = 0; i < 20; i++) {
            limitador.adquirir("americas");
        }
        assertThat(reloj.esperas).isEmpty();

        limitador.adquirir("americas");
        assertThat(reloj.esperas).containsExactly(Duration.ofSeconds(1));
    }

    @Test
    void respetaElLimiteDeCienCadaDosMinutos() {
        for (int i = 0; i < 100; i++) {
            limitador.adquirir("europe");
            reloj.avanzar(Duration.ofMillis(100));   // 10 por segundo: nunca toca el límite de 20/s
        }
        reloj.esperas.clear();

        limitador.adquirir("europe");

        // La primera entró en t=0 y libera su lugar a los 120 s; pasaron 10 s.
        assertThat(reloj.esperas).containsExactly(Duration.ofSeconds(110));
    }

    @Test
    void lasPeticionesEnColaReservanTurnosSucesivos() {
        for (int i = 0; i < 20; i++) {
            limitador.adquirir("asia");
        }
        // Dos peticiones que llegan juntas sin turno libre: una sale al segundo 1, la otra también
        // (entran 20 por segundo), no se pisan ni se pierden.
        reloj.esperas.clear();
        var turnos = new java.util.ArrayList<Duration>();
        for (int i = 0; i < 21; i++) {
            limitador.adquirir("asia");
        }
        turnos.addAll(reloj.esperas);
        assertThat(turnos).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(1));
    }

    @Test
    void siElTurnoSuperaLaEsperaMaximaFallaRapido() {
        var estricto = new LimitadorDeTasa(List.of(new RiotClienteProperties.Limite(1, Duration.ofSeconds(60))),
                Duration.ofSeconds(10), reloj, reloj);
        estricto.adquirir("sea");

        assertThatThrownBy(() -> estricto.adquirir("sea")).isInstanceOf(RiotException.NoDisponible.class);
        assertThat(reloj.esperas).isEmpty();
    }

    @Test
    void unBloqueoFrenaATodoElCluster() {
        limitador.bloquear("americas", reloj.instant().plusSeconds(7));

        limitador.adquirir("americas");
        limitador.adquirir("europe");

        assertThat(reloj.esperas).containsExactly(Duration.ofSeconds(7));
    }

    @Test
    void cadaClusterTieneSuPropioLimite() {
        for (int i = 0; i < 20; i++) {
            limitador.adquirir("americas");
        }
        limitador.adquirir("asia");

        assertThat(reloj.esperas).isEmpty();
    }
}
