package com.genlol.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Smoke: la app arranca contra Postgres real (Testcontainers) y expone /health. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthEndpointIT {

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

    private HttpResponse<String> get(String path, String origin) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (origin != null) {
            builder.header("Origin", origin);
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void healthResponde200ConCabecerasDeSeguridad() throws Exception {
        var response = get("/health", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
        assertThat(response.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
    }

    @Test
    void ningunaRutaHttpLanzaElBackfillDeItems() throws Exception {
        // KAN-60: el backfill es un comando manual (perfil "backfill"), sin endpoint.
        for (String ruta : new String[] {"/backfill", "/backfill-items", "/admin/backfill", "/actuator/backfill"}) {
            var get = get(ruta, null);
            var post = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta))
                    .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(get.statusCode()).as("GET " + ruta).isEqualTo(404);
            assertThat(post.statusCode()).as("POST " + ruta).isIn(404, 405);
        }
    }

    @Test
    void corsAceptaElOrigenDelFrontend() throws Exception {
        var response = get("/health", "http://localhost:5173");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
    }

    @Test
    void corsRechazaOrigenesNoPermitidos() throws Exception {
        var response = get("/health", "https://malicioso.example");

        assertThat(response.statusCode()).isEqualTo(403);
    }
}
