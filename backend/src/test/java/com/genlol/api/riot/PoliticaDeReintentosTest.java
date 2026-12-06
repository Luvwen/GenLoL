package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class PoliticaDeReintentosTest {

    private PoliticaDeReintentos politica(double azar) {
        return new PoliticaDeReintentos(Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130), () -> azar);
    }

    @Test
    void elBackoffSeDuplicaHastaElTope() {
        PoliticaDeReintentos sinJitter = politica(1.0);

        assertThat(sinJitter.backoff(0)).isEqualTo(Duration.ofMillis(500));
        assertThat(sinJitter.backoff(1)).isEqualTo(Duration.ofMillis(1000));
        assertThat(sinJitter.backoff(2)).isEqualTo(Duration.ofMillis(2000));
        assertThat(sinJitter.backoff(10)).isEqualTo(Duration.ofSeconds(8));
        assertThat(sinJitter.backoff(1000)).isEqualTo(Duration.ofSeconds(8));
    }

    @Test
    void elJitterDejaLaEsperaEntreLaMitadYElTotal() {
        assertThat(politica(0.0).backoff(2)).isEqualTo(Duration.ofMillis(1000));
        assertThat(politica(0.5).backoff(2)).isEqualTo(Duration.ofMillis(1500));
    }

    @Test
    void un429RespetaRetryAfterSinRecortarlo() {
        PoliticaDeReintentos p = politica(1.0);

        assertThat(p.espera429("7", 0)).isEqualTo(Duration.ofSeconds(7));
        assertThat(p.espera429("3600", 0)).isEqualTo(Duration.ofSeconds(3600));
    }

    @Test
    void sinRetryAfterValidoUsaElBackoff() {
        PoliticaDeReintentos p = politica(1.0);

        assertThat(p.espera429(null, 1)).isEqualTo(Duration.ofMillis(1000));
        assertThat(p.espera429("Wed, 21 Oct 2026 07:28:00 GMT", 0)).isEqualTo(Duration.ofMillis(500));
        assertThat(p.espera429("-5", 0)).isEqualTo(Duration.ofMillis(500));
    }
}
