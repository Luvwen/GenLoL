package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class TopeGlobalTest {

    private static final class Reloj extends Clock {
        Instant ahora = Instant.parse("2026-12-06T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }

    @Test
    void permiteHastaElMaximoPorMinutoYLuegoIndicaLaEspera() {
        var reloj = new Reloj();
        var tope = new TopeGlobal(2, reloj);

        assertThat(tope.tomar()).isZero();
        reloj.ahora = reloj.ahora.plusSeconds(20);
        assertThat(tope.tomar()).isZero();
        assertThat(tope.tomar()).isEqualTo(40);

        // Al minuto exacto del primer uso, se libera un lugar.
        reloj.ahora = reloj.ahora.plus(Duration.ofSeconds(40));
        assertThat(tope.tomar()).isZero();
    }
}
