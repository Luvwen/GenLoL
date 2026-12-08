package com.genlol.api.observabilidad;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class AlertasTest {

    private final SimpleMeterRegistry registro = new SimpleMeterRegistry();
    private final AlertasProperties props = new AlertasProperties(Duration.ofMinutes(5), 3, 2, Duration.ofMinutes(30));

    private void errores(String estado, int cuantos) {
        Timer t = registro.timer("http.server.requests", "status", estado, "uri", "/perfiles/{region}/{riotId}");
        for (int i = 0; i < cuantos; i++) {
            t.record(Duration.ofMillis(5));
        }
    }

    @Test
    void alertaCuandoLos5xxDelIntervaloPasanElUmbralYSeSilenciaUnRato(CapturedOutput salida) {
        errores("500", 10);    // previos al arranque: no cuentan
        var alertas = new Alertas(registro, props, Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC));

        errores("502", 2);
        errores("404", 50);
        alertas.evaluar();
        assertThat(salida.getOut()).doesNotContain("ALERTA");

        errores("503", 3);
        alertas.evaluar();
        assertThat(salida.getOut()).contains("ALERTA ERRORES_5XX: 3 errores 5xx");
        assertThat(registro.counter("genlol.alertas", "tipo", "ERRORES_5XX").count()).isEqualTo(1);

        errores("500", 5);
        alertas.evaluar();
        assertThat(registro.counter("genlol.alertas", "tipo", "ERRORES_5XX").count()).isEqualTo(1);
    }

    @Test
    void aDemandaSoloEvaluaUnaVezPorIntervalo(CapturedOutput salida) {
        var reloj = new com.genlol.api.limites.LimitadorPorIpTest.Reloj();
        var alertas = new Alertas(registro, props, reloj);
        errores("500", 3);

        alertas.evaluarSiToca();
        assertThat(salida.getOut()).doesNotContain("ALERTA");

        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(5));
        alertas.evaluarSiToca();
        alertas.evaluarSiToca();
        assertThat(registro.counter("genlol.alertas", "tipo", "ERRORES_5XX").count()).isEqualTo(1);
    }

    @Test
    void alertaPorActualizacionesFallidasRepetidas(CapturedOutput salida) {
        var alertas = new Alertas(registro, props, Clock.systemUTC());
        registro.counter("genlol.actualizaciones", "resultado", "exito").increment(10);
        registro.counter("genlol.actualizaciones", "resultado", "fallo").increment(2);

        alertas.evaluar();

        assertThat(salida.getOut()).contains("ALERTA ACTUALIZACIONES_FALLIDAS: 2 Actualizaciones fallidas");
    }

    @Test
    void alertaSiHayPartidasSinItemsYNoSiDaCeroOSinDato(CapturedOutput salida) {
        var valor = new AtomicReference<Double>(0d);
        Gauge.builder(Alertas.PARTIDAS_SIN_ITEMS, valor, AtomicReference::get)
                .register(registro);
        var alertas = new Alertas(registro, props, Clock.systemUTC());

        alertas.evaluar();
        valor.set(Double.NaN);
        alertas.evaluar();
        assertThat(salida.getOut()).doesNotContain("ALERTA");

        valor.set(4d);
        alertas.evaluar();
        alertas.evaluar();
        assertThat(salida.getOut()).contains("ALERTA PARTIDAS_SIN_ITEMS: 4 Partidas sin ítems");
        // Silencio: una sola alerta aunque siga arriba de 0.
        assertThat(registro.counter("genlol.alertas", "tipo", "PARTIDAS_SIN_ITEMS").count()).isEqualTo(1);
    }
}
