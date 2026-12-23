package com.genlol.api.limites;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

public class LimitadorPorIpTest {

    /** Reloj que avanza a mano. */
    public static final class Reloj extends Clock {
        public Instant ahora = Instant.parse("2026-12-06T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }

    private final Reloj reloj = new Reloj();
    private final LimitadorPorIp limitador = new LimitadorPorIp(
            new LimitesProperties(true, Duration.ofMinutes(1), 3, 2, 1, 1, 1, 1, 2, Duration.ofMinutes(10), Duration.ofMinutes(10), 0, 100),
            reloj);

    @Test
    void conElTopeDeClavesLlenoUnaClaveNuevaSeRechazaYLasConocidasSiguen() {
        var chico = new LimitadorPorIp(
                new LimitesProperties(true, Duration.ofMinutes(1), 3, 2, 1, 1, 1, 1, 2, Duration.ofMinutes(10), Duration.ofMinutes(10), 0, 2),
                reloj);
        assertThat(chico.intentar("g|1", 3)).isZero();
        assertThat(chico.intentar("g|2", 3)).isZero();

        assertThat(chico.intentar("g|3", 3)).isPositive();
        assertThat(chico.intentar("g|1", 3)).isZero();

        reloj.ahora = reloj.ahora.plusSeconds(61);   // vencen: la purga libera lugar
        assertThat(chico.intentar("g|3", 3)).isZero();
    }

    @Test
    void dejaPasarHastaElTopeYDespuesPideEsperarHastaElFinDeLaVentana() {
        assertThat(limitador.intentar("g|1.1.1.1", 3)).isZero();
        assertThat(limitador.intentar("g|1.1.1.1", 3)).isZero();
        reloj.ahora = reloj.ahora.plusSeconds(20);
        assertThat(limitador.intentar("g|1.1.1.1", 3)).isZero();

        assertThat(limitador.intentar("g|1.1.1.1", 3)).isEqualTo(40);
        reloj.ahora = reloj.ahora.plusSeconds(39).plusMillis(500);
        assertThat(limitador.intentar("g|1.1.1.1", 3)).isEqualTo(1);
    }

    @Test
    void alVencerLaVentanaArrancaDeCeroYCadaClaveCuentaAparte() {
        for (int i = 0; i < 3; i++) {
            limitador.intentar("g|1.1.1.1", 3);
        }
        assertThat(limitador.intentar("g|1.1.1.1", 3)).isPositive();
        assertThat(limitador.intentar("g|2.2.2.2", 3)).isZero();

        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(1));
        assertThat(limitador.intentar("g|1.1.1.1", 3)).isZero();
    }

    @Test
    void muchosRiotIdsDistintosBloqueanLaIpUnRato() {
        assertThat(limitador.registrarBusqueda("1.1.1.1", "a-las")).isZero();
        assertThat(limitador.registrarBusqueda("1.1.1.1", "a-las")).isZero();
        assertThat(limitador.registrarBusqueda("1.1.1.1", "b-las")).isZero();

        assertThat(limitador.registrarBusqueda("1.1.1.1", "c-las")).isEqualTo(600);
        assertThat(limitador.bloqueada("1.1.1.1")).isEqualTo(600);
        assertThat(limitador.bloqueada("2.2.2.2")).isZero();

        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(10));
        assertThat(limitador.bloqueada("1.1.1.1")).isZero();
    }
}
