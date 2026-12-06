package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;

import org.junit.jupiter.api.Test;

class CacheNoEncontradosTest {

    @Test
    void recuerdaPorUnRatoSinDistinguirMayusculasNiRegionesAjenas() {
        Instant t0 = Instant.parse("2026-01-01T00:00:00Z");
        var cache = new CacheNoEncontrados(Duration.ofMinutes(5), Clock.fixed(t0, ZoneOffset.UTC));
        cache.agregar(RiotId.parsear("Nadie#XYZ"), Plataforma.LA2);

        assertThat(cache.contiene(RiotId.parsear("NADIE#xyz"), Plataforma.LA2)).isTrue();
        assertThat(cache.contiene(RiotId.parsear("Nadie#XYZ"), Plataforma.NA1)).isFalse();

        var despues = new CacheNoEncontrados(Duration.ofMinutes(5), Clock.fixed(t0.plusSeconds(301), ZoneOffset.UTC));
        despues.agregar(RiotId.parsear("Otro#XYZ"), Plataforma.LA2);
        assertThat(despues.contiene(RiotId.parsear("Otro#XYZ"), Plataforma.LA2)).isTrue();
    }

    @Test
    void venceDespuesDelTtl() {
        var reloj = new Clock() {
            Instant ahora = Instant.parse("2026-01-01T00:00:00Z");

            @Override
            public Instant instant() {
                return ahora;
            }

            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }
        };
        var cache = new CacheNoEncontrados(Duration.ofMinutes(5), reloj);
        cache.agregar(RiotId.parsear("Nadie#XYZ"), Plataforma.LA2);

        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(5));

        assertThat(cache.contiene(RiotId.parsear("Nadie#XYZ"), Plataforma.LA2)).isFalse();
    }
}
