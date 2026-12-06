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
    void semiabiertoDejaPasarUnaSolaPrueba() {
        abrirConFallas();
        reloj.avanzar(Duration.ofSeconds(30));

        assertThatCode(circuito::verificar).doesNotThrowAnyException();
        assertThatThrownBy(circuito::verificar).isInstanceOf(RiotException.NoDisponible.class);
    }

    @Test
    void unaFallaEnSemiabiertoLoReabreEnseguida() {
        abrirConFallas();
        reloj.avanzar(Duration.ofSeconds(30));
        circuito.verificar();

        circuito.falla();

        assertThatThrownBy(circuito::verificar).isInstanceOf(RiotException.NoDisponible.class);
    }

    @Test
    void unExitoEnSemiabiertoLoCierraYReiniciaLaCuenta() {
        abrirConFallas();
        reloj.avanzar(Duration.ofSeconds(30));
        circuito.verificar();

        circuito.exito();
        circuito.falla();
        circuito.falla();

        assertThatCode(circuito::verificar).doesNotThrowAnyException();
        assertThatCode(circuito::verificar).doesNotThrowAnyException();
    }

    @Test
    void unaPruebaSinResultadoVenceYPermiteOtra() {
        abrirConFallas();
        reloj.avanzar(Duration.ofSeconds(30));
        circuito.verificar();

        reloj.avanzar(Duration.ofSeconds(30));

        assertThatCode(circuito::verificar).doesNotThrowAnyException();
    }

    private void abrirConFallas() {
        circuito.falla();
        circuito.falla();
        circuito.falla();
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
