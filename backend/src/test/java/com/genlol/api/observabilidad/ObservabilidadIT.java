package com.genlol.api.observabilidad;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.TestcontainersConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;
import com.genlol.api.ingesta.PartidasDePruebaPublicas;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Correlación, logs sin PII y métricas protegidas (KAN-25). */
@ExtendWith(OutputCaptureExtension.class)
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ObservabilidadIT {

    // Al azar en cada corrida: un literal fijo lo marcan los escáneres de secretos.
    private static final String TOKEN = java.util.UUID.randomUUID().toString();

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        registro.add("genlol.metricas.token", () -> TOKEN);
        registro.add("genlol.limites.saltos-proxy", () -> "1");
    }

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> get(String ruta, String... cabeceras) throws Exception {
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta));
        if (cabeceras.length > 0) {
            pedido.headers(cabeceras);
        }
        return http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void cadaPeticionLlevaSuIdYLosLogsNoTienenRiotIdPuuidNiIp(CapturedOutput salida) throws Exception {
        String puuid = "puuid-secreto-observabilidad-0001";
        riot.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                urlEqualTo("/riot/account/v1/accounts/by-riot-id/Secreto%20Nombre/ZZTOP"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"Secreto Nombre\",\"tagLine\":\"ZZTOP\"}")));
        riot.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson("[\"LA2_77001\"]")));
        riot.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/lol/match/v5/matches/LA2_77001"))
                .willReturn(okJson(PartidasDePruebaPublicas.jsonVariado("LA2_77001", puuid, 420, -1))));

        var respuesta = get("/perfiles/la2/Secreto%20Nombre-ZZTOP", "X-Forwarded-For", "198.51.100.77");

        assertThat(respuesta.statusCode()).isEqualTo(200);
        String id = respuesta.headers().firstValue("X-Request-Id").orElseThrow();
        assertThat(id).matches("[0-9a-f]{16}");
        String logs = salida.getAll();
        assertThat(logs).contains("[" + id + "]").contains("GET /perfiles/{region}/{riotId} -> 200");
        assertThat(logs).doesNotContain("Secreto").doesNotContain("ZZTOP").doesNotContain(puuid)
                .doesNotContain("198.51.100.77");
    }

    @Test
    void siRiotFallaElWarnTampocoTieneDatosPersonales(CapturedOutput salida) throws Exception {
        riot.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                urlEqualTo("/riot/account/v1/accounts/by-riot-id/Fallido%20Nombre/QQBAR"))
                .willReturn(aResponse().withStatus(500)));

        var respuesta = get("/perfiles/la2/Fallido%20Nombre-QQBAR", "X-Forwarded-For", "198.51.100.88");

        assertThat(respuesta.statusCode()).isGreaterThanOrEqualTo(500);
        String logs = salida.getAll();
        assertThat(logs).contains("WARN");
        assertThat(logs).doesNotContain("Fallido").doesNotContain("QQBAR").doesNotContain("198.51.100.88");
    }

    @Test
    void unIdDeCorrelacionValidoQueMandaElClienteSeRespetaYUnoRaroNo() throws Exception {
        assertThat(get("/partidas/LA2_1", "X-Request-Id", "front-abc12345").headers().firstValue("X-Request-Id"))
                .hasValue("front-abc12345");
        assertThat(get("/partidas/LA2_1", "X-Request-Id", "<script>alert(1)</script>").headers().firstValue("X-Request-Id"))
                .hasValueSatisfying(v -> assertThat(v).matches("[0-9a-f]{16}"));
    }

    @Test
    void lasMetricasSoloSeVenConElTokenEIncluyenLatenciaErroresYCuotaDeRiot() throws Exception {
        get("/partidas/LA2_1");   // genera http.server.requests

        var sinToken = get("/metrics");
        assertThat(sinToken.statusCode()).isEqualTo(404);
        assertThat(sinToken.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        assertThat(sinToken.body()).contains("\"codigo\":\"RECURSO_NO_ENCONTRADO\"");
        assertThat(get("/metrics", "Authorization", "Bearer otro").statusCode()).isEqualTo(404);
        // Codificar la ruta o agregarle parámetros no saltea el token.
        assertThat(get("/%6Detrics").statusCode()).isEqualTo(404);
        assertThat(get("/metrics;x=1").statusCode()).isEqualTo(404);
        assertThat(get("/metrics;x=1/genlol.alertas").statusCode()).isEqualTo(404);
        var metricas = get("/metrics", "Authorization", "Bearer " + TOKEN);
        assertThat(metricas.statusCode()).isEqualTo(200);
        assertThat(metricas.body()).contains("http.server.requests");

        riot.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                urlPathMatching("/riot/account/v1/accounts/by-riot-id/.*")).willReturn(aResponse().withStatus(404)));
        get("/perfiles/la2/Nadie%20Mas-LAS");
        var cuota = get("/metrics/genlol.riot.solicitudes", "Authorization", "Bearer " + TOKEN);
        assertThat(cuota.statusCode()).isEqualTo(200);
        assertThat(cuota.body()).contains("\"resultado\"").contains("404");
    }
}
