package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

class LimitadorDeTasaTest {

    private final RelojFalso reloj = new RelojFalso();
    private final LimitadorDeTasa limitador = new LimitadorDeTasa(List.of(
            new RiotClienteProperties.Limite(20, Duration.ofSeconds(1)),
            new RiotClienteProperties.Limite(100, Duration.ofSeconds(120))), reloj, reloj);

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
    void cadaClusterTieneSuPropioLimite() {
        for (int i = 0; i < 20; i++) {
            limitador.adquirir("americas");
        }
        limitador.adquirir("asia");

        assertThat(reloj.esperas).isEmpty();
    }
}
