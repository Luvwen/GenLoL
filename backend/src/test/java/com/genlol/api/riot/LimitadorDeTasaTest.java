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
    void lasPeticionesSimultaneasReservanTurnosFuturosEnOrden() {
        // El reloj no avanza al dormir: simula muchas peticiones que llegan en el mismo instante.
        var esperas = new java.util.ArrayList<Duration>();
        var quieto = new LimitadorDeTasa(List.of(new RiotClienteProperties.Limite(20, Duration.ofSeconds(1))),
                Duration.ofSeconds(130), reloj, esperas::add);

        for (int i = 0; i < 41; i++) {
            quieto.adquirir("asia");
        }

        // 1-20 salen ya, 21-40 al segundo 1, la 41 al segundo 2.
        assertThat(esperas).hasSize(21);
        assertThat(esperas.subList(0, 20)).containsOnly(Duration.ofSeconds(1));
        assertThat(esperas.get(20)).isEqualTo(Duration.ofSeconds(2));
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

    @Test
    void intentarAhoraReservaSoloConCupoInmediatoYNuncaEspera() {
        // 20 por segundo con 30 % reservado a las prioritarias: 14 turnos para las de baja prioridad.
        for (int i = 0; i < 14; i++) {
            assertThat(limitador.intentarAhora("la2")).as("intento " + i).isTrue();
        }
        assertThat(limitador.intentarAhora("la2")).isFalse();
        assertThat(reloj.esperas).isEmpty();

        // Las prioritarias todavía tienen sus 6, y al pasar la ventana vuelve a haber cupo.
        for (int i = 0; i < 6; i++) {
            limitador.adquirir("la2");
        }
        assertThat(reloj.esperas).isEmpty();
        reloj.avanzar(Duration.ofSeconds(2));
        assertThat(limitador.intentarAhora("la2")).isTrue();
    }

    @Test
    void intentarAhoraNoSeCuelaDelanteDeTurnosFuturosNiDeUnBloqueo() {
        // El reloj no avanza al dormir: la 21 queda reservada un segundo más adelante.
        var quieto = new LimitadorDeTasa(List.of(new RiotClienteProperties.Limite(20, Duration.ofSeconds(1))),
                Duration.ofSeconds(130), reloj, d -> { });
        for (int i = 0; i < 21; i++) {
            quieto.adquirir("euw1");
        }
        assertThat(quieto.intentarAhora("euw1")).isFalse();

        quieto.bloquear("na1", reloj.instant().plusSeconds(30));
        assertThat(quieto.intentarAhora("na1")).isFalse();
        assertThat(quieto.intentarAhora("otro")).isTrue();       // otro host: independiente
    }
}
