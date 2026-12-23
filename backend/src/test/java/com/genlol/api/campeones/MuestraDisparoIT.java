package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.apex.ApexResumenService;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Testcontainers;

/** KAN-111: un pedido rechazado (400 o 429) no dispara el ciclo; uno válido sí. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "genlol.limites.habilitado=true", "genlol.limites.campeones=1", "genlol.limites.saltos-proxy=1"})
class MuestraDisparoIT {

    @LocalServerPort
    int port;

    @MockitoSpyBean
    ApexResumenService resumen;

    private final HttpClient http = HttpClient.newHttpClient();

    private int pedir(String ruta, String ip) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                .header("X-Forwarded-For", ip).build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test
    void unPedidoRechazadoNoDisparaElCiclo() throws Exception {
        assertThat(pedir("/campeones/1/estadisticas?rol=MEDIO", "203.0.113.90")).isEqualTo(400);
        assertThat(pedir("/campeones/1/estadisticas", "203.0.113.90")).isEqualTo(429);
        Thread.sleep(500);
        verify(resumen, never()).calcularSiCorresponde();

        assertThat(pedir("/campeones/1/estadisticas", "203.0.113.91")).isEqualTo(200);
        verify(resumen, timeout(5_000)).calcularSiCorresponde();
    }
}
