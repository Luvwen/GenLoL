package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class CircuitoTest {

    private final RelojFalso reloj = new RelojFalso();
    private final Circuito circuito = new Circuito(3, Duration.ofSeconds(30), reloj);

    @Test
    void seAbreTrasLasFallasSeguidasYSeCierraAlVencer() {
        circuito.falla();
        circuito.falla();
        assertThatCode(circuito::verificar).doesNotThrowAnyException();

        circuito.falla();
        assertThatThrownBy(circuito::verificar).isInstanceOf(RiotException.NoDisponible.class);

        reloj.avanzar(Duration.ofSeconds(30));
        assertThatCode(circuito::verificar).doesNotThrowAnyException();
    }

    @Test
    void unExitoReiniciaLaCuenta() {
        circuito.falla();
        circuito.falla();
        circuito.exito();
        circuito.falla();

        assertThatCode(circuito::verificar).doesNotThrowAnyException();
    }
}
