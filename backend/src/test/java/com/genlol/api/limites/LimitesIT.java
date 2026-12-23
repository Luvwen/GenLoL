package com.genlol.api.limites;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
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

/** Límites por IP de punta a punta (KAN-25): HTTP real detrás de un proxy simulado (X-Forwarded-For). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LimitesIT {

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        registro.add("genlol.riot.cliente.fallas-para-abrir-circuito", () -> "1000");
        registro.add("genlol.limites.habilitado", () -> "true");
        registro.add("genlol.limites.general", () -> "30");
        registro.add("genlol.limites.busqueda", () -> "10");
        registro.add("genlol.limites.actualizar", () -> "2");
        registro.add("genlol.limites.rangos", () -> "3");
        registro.add("genlol.limites.leaderboard", () -> "3");
        registro.add("genlol.limites.campeones", () -> "3");
        registro.add("genlol.limites.distintos", () -> "4");
        registro.add("genlol.limites.saltos-proxy", () -> "1");
    }

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> pedir(String metodo, String ruta, String xff) throws Exception {
        var pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                .header("X-Forwarded-For", xff)
                .method(metodo, HttpRequest.BodyPublishers.noBody());
        if (!"HEAD".equals(metodo)) {       // CORS no admite HEAD: con Origin respondería 403
            pedido.header("Origin", "http://localhost:5173");
        }
        return http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String perfil(String nombre) {
        return "/perfiles/la2/" + URLEncoder.encode(nombre, StandardCharsets.UTF_8).replace("+", "%20") + "-LAS";
    }

    private void riotNoLoConoce() {
        riot.stubFor(get(urlPathMatching("/riot/account/v1/accounts/by-riot-id/.*")).willReturn(aResponse().withStatus(404)));
    }

    @Test
    void pasarseDelLimiteDevuelve429ConRetryAfterYCorsParaQueElFrontLoLea() throws Exception {
        riotNoLoConoce();
        for (int i = 0; i < 10; i++) {
            assertThat(pedir("GET", perfil("Repetido"), "203.0.113.10").statusCode()).isEqualTo(404);
        }

        var rechazo = pedir("GET", perfil("Repetido"), "203.0.113.10");

        assertThat(rechazo.statusCode()).isEqualTo(429);
        assertThat(Long.parseLong(rechazo.headers().firstValue("Retry-After").orElseThrow())).isBetween(1L, 60L);
        assertThat(rechazo.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        assertThat(rechazo.body()).contains("\"codigo\":\"LIMITE_EXCEDIDO\"");
        assertThat(rechazo.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
        assertThat(rechazo.headers().firstValue("Access-Control-Expose-Headers")).hasValue("Retry-After");
    }

    @Test
    void elLimiteEsPorIpYNoSePuedeEsquivarFalsificandoXForwardedFor() throws Exception {
        riotNoLoConoce();
        for (int i = 0; i < 2; i++) {
            pedir("POST", perfil("Ajeno") + "/actualizar", "1.1.1.1, 203.0.113.20");
        }
        assertThat(pedir("POST", perfil("Ajeno") + "/actualizar", "1.1.1.1, 203.0.113.20").statusCode()).isEqualTo(429);

        // Lo que el cliente agrega a la izquierda no cuenta: sigue siendo la misma IP real.
        assertThat(pedir("POST", perfil("Ajeno") + "/actualizar", "9.9.9.9, 203.0.113.20").statusCode()).isEqualTo(429);
        // Otro cliente no se ve afectado.
        assertThat(pedir("POST", perfil("Ajeno") + "/actualizar", "203.0.113.21").statusCode()).isEqualTo(404);
        // Ni la lectura de una Partida de la misma IP (otro nivel).
        assertThat(pedir("GET", "/partidas/LA2_1", "203.0.113.20").statusCode()).isEqualTo(404);
    }

    @Test
    void losRangosDeUnaPartidaTienenSuPropioLimiteMasEstrictoQueElDetalle() throws Exception {
        // La Partida no existe (404), pero cada pedido cuenta contra el nivel "rangos" (3 por ventana).
        for (int i = 0; i < 3; i++) {
            assertThat(pedir("GET", "/partidas/LA2_" + i + "/rangos", "203.0.113.50").statusCode()).isEqualTo(404);
        }
        var rechazo = pedir("GET", "/partidas/LA2_9/rangos", "203.0.113.50");
        assertThat(rechazo.statusCode()).isEqualTo(429);
        assertThat(rechazo.body()).contains("\"codigo\":\"LIMITE_EXCEDIDO\"");

        // El detalle de la misma IP sigue en el nivel general (30), y otra IP no se ve afectada.
        assertThat(pedir("GET", "/partidas/LA2_1", "203.0.113.50").statusCode()).isEqualTo(404);
        assertThat(pedir("GET", "/partidas/LA2_9/rangos", "203.0.113.51").statusCode()).isEqualTo(404);
    }

    @Test
    void elLeaderboardTieneSuPropioTopePorIp() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(pedir("GET", "/leaderboard", "203.0.113.70").statusCode()).isEqualTo(200);
        }
        var rechazo = pedir("GET", "/leaderboard", "203.0.113.70");
        assertThat(rechazo.statusCode()).isEqualTo(429);
        assertThat(rechazo.body()).contains("\"codigo\":\"LIMITE_EXCEDIDO\"");
        assertThat(rechazo.headers().firstValue("Retry-After")).isPresent();

        // Otra IP no se ve afectada, y la misma IP sigue leyendo el resto de la API (otro nivel).
        assertThat(pedir("GET", "/leaderboard", "203.0.113.71").statusCode()).isEqualTo(200);
        assertThat(pedir("GET", "/partidas/LA2_1", "203.0.113.70").statusCode()).isEqualTo(404);
    }

    @Test
    void lasEstadisticasDeCampeonTienenSuPropioTopeYCodificarLaRutaNoLoEsquiva() throws Exception {
        String[] variantes = {"/campeones/1/estadisticas", "/%63ampeones/1/estadisticas",
                "/campeones;a=b/1/estadisticas"};
        for (String variante : variantes) {
            assertThat(pedir("GET", variante, "203.0.113.80").statusCode()).as(variante).isEqualTo(200);
        }
        for (String variante : variantes) {
            var rechazo = pedir("GET", variante, "203.0.113.80");
            assertThat(rechazo.statusCode()).as(variante).isEqualTo(429);
            assertThat(rechazo.body()).contains("\"codigo\":\"LIMITE_EXCEDIDO\"");
            assertThat(rechazo.headers().firstValue("Retry-After")).isPresent();
        }
        // HEAD ejecuta la misma lectura: cuenta en el mismo tope.
        assertThat(pedir("HEAD", variantes[0], "203.0.113.80").statusCode()).isEqualTo(429);
        for (int i = 0; i < 3; i++) {
            assertThat(pedir("HEAD", variantes[0], "203.0.113.82").statusCode()).isEqualTo(200);
        }
        assertThat(pedir("HEAD", variantes[0], "203.0.113.82").statusCode()).isEqualTo(429);
        // Otra IP no se ve afectada, y la misma IP sigue leyendo el resto de la API (otro nivel).
        assertThat(pedir("GET", variantes[0], "203.0.113.81").statusCode()).isEqualTo(200);
        assertThat(pedir("GET", "/partidas/LA2_1", "203.0.113.80").statusCode()).isEqualTo(404);
    }

    @Test
    void busquedasAbusivasDeRiotIdsDistintosNoAgotanLaCuotaDeRiot() throws Exception {
        riotNoLoConoce();
        int antes = riot.findAll(getRequestedFor(urlPathMatching("/riot/account/v1/accounts/by-riot-id/.*"))).size();

        int rechazadas = 0;
        for (int i = 0; i < 20; i++) {
            if (pedir("GET", perfil("Scraper " + i), "203.0.113.30").statusCode() == 429) {
                rechazadas++;
            }
        }

        int llamadasARiot = riot.findAll(getRequestedFor(urlPathMatching("/riot/account/v1/accounts/by-riot-id/.*"))).size() - antes;
        assertThat(llamadasARiot).isLessThanOrEqualTo(4);
        assertThat(rechazadas).isEqualTo(16);
        // Bloqueada por enumeración: tampoco puede leer otras cosas por un rato.
        assertThat(pedir("GET", "/partidas/LA2_1", "203.0.113.30").statusCode()).isEqualTo(429);
    }

    @Test
    void enumerarPerfilesPorLosRasgosDePersonajeTambienSeBloquea() throws Exception {
        int rechazadas = 0;
        for (int i = 0; i < 8; i++) {
            if (pedir("GET", perfil("Rasgos " + i) + "/personajes/1/rasgos", "203.0.113.40").statusCode() == 429) {
                rechazadas++;
            }
        }
        assertThat(rechazadas).isEqualTo(4);
        assertThat(pedir("GET", "/partidas/LA2_1", "203.0.113.40").statusCode()).isEqualTo(429);
    }

    @Test
    void conElLimiteAgotadoHealthYElPreflightSiguenRespondiendo() throws Exception {
        riotNoLoConoce();
        for (int i = 0; i < 2; i++) {
            pedir("POST", perfil("Prefl") + "/actualizar", "203.0.113.40");
        }
        assertThat(pedir("POST", perfil("Prefl") + "/actualizar", "203.0.113.40").statusCode()).isEqualTo(429);

        assertThat(pedir("GET", "/health", "203.0.113.40").statusCode()).isEqualTo(200);
        var preflight = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + perfil("Prefl") + "/actualizar"))
                .header("X-Forwarded-For", "203.0.113.40")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(preflight.statusCode()).isEqualTo(200);
        assertThat(preflight.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
    }

    @Test
    void codificarLaRutaNoEsquivaElLimite() throws Exception {
        riotNoLoConoce();
        String[] variantes = {"/perfile%73/la2/Codif-LAS", "/perfiles;a=b/la2/Codif-LAS", "/perfiles/la2/Codif-LAS"};
        int rechazadas = 0;
        for (int i = 0; i < 12; i++) {
            if (pedir("GET", variantes[i % 3], "203.0.113.50").statusCode() == 429) {
                rechazadas++;
            }
        }
        assertThat(rechazadas).isEqualTo(2);   // tope de búsqueda 10: las tres formas cuentan igual
    }

    @Test
    void elRechazoLlevaLasCabecerasDeSeguridad() throws Exception {
        riotNoLoConoce();
        for (int i = 0; i < 2; i++) {
            pedir("POST", perfil("Cabe") + "/actualizar", "203.0.113.60");
        }
        var rechazo = pedir("POST", perfil("Cabe") + "/actualizar", "203.0.113.60");
        assertThat(rechazo.statusCode()).isEqualTo(429);
        assertThat(rechazo.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
    }

    @Test
    void enumerarPerfilesPorElResumenLaSerieDeLpOElHistorialTambienSeBloquea() throws Exception {
        String[] sufijos = {"/resumen", "/lp", "/partidas?pagina=1"};
        int rechazadas = 0;
        for (int i = 0; i < 8; i++) {
            String sufijo = sufijos[i % sufijos.length];
            if (pedir("GET", perfil("Resumen " + i) + sufijo, "203.0.113.41").statusCode() == 429) {
                rechazadas++;
            }
        }
        assertThat(rechazadas).isEqualTo(4);
        assertThat(pedir("GET", "/partidas/LA2_1", "203.0.113.41").statusCode()).isEqualTo(429);
    }
}
