package com.genlol.api.campeones;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.temporaryRedirect;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.util.unit.DataSize;

/** Los controles de la descarga del catálogo (KAN-108) contra un Data Dragon falso. */
class CatalogoItemsClienteTest {

    static final String ITEMS = "/cdn/16.24.1/data/es_MX/item.json";
    private static final long TOPE = DataSize.ofMegabytes(5).toBytes();

    @RegisterExtension
    static WireMockExtension ddragon = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    static String recorte() {
        try (var datos = CatalogoItemsClienteTest.class.getResourceAsStream("/ddragon/item-recorte.json")) {
            return new String(datos.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static CatalogoItems descargar(Duration plazo) {
        try (var cliente = new CatalogoItemsCliente(ddragon.baseUrl(), plazo, TOPE)) {
            return cliente.get();
        }
    }

    private static void fallaCon(Duration plazo, Integer estado, String tipo) {
        assertThatThrownBy(() -> descargar(plazo)).isInstanceOfSatisfying(CatalogoItemsCliente.Fallo.class, e -> {
            assertThat(e.estado()).isEqualTo(estado);
            assertThat(e.tipo()).isEqualTo(tipo);
            assertThat(e.getMessage()).doesNotContain("http").doesNotContain("cdn");
        });
    }

    private static void versiones(String cuerpo) {
        ddragon.stubFor(get(urlEqualTo("/api/versions.json")).willReturn(okJson(cuerpo)));
    }

    @Test
    void pideLaPrimeraVersionYSuItemJsonSinLaClaveDeRiot() {
        versiones("[\"16.24.1\",\"16.23.1\"]");
        ddragon.stubFor(get(urlEqualTo(ITEMS)).willReturn(okJson(recorte())));

        assertThat(descargar(Duration.ofSeconds(5)).completos()).contains(3031, 3006);

        var pedidos = ddragon.findAll(getRequestedFor(urlMatching(".*")));
        assertThat(pedidos).hasSize(2)
                .noneMatch(p -> p.containsHeader("X-Riot-Token") || p.containsHeader("Authorization"));
    }

    @Test
    void noSigueRedirecciones() {
        ddragon.stubFor(get(urlEqualTo("/api/versions.json")).willReturn(temporaryRedirect("/otro")));
        ddragon.stubFor(get(urlEqualTo("/otro")).willReturn(okJson("[\"16.24.1\"]")));

        fallaCon(Duration.ofSeconds(5), 302, "EstadoHttp");
        assertThat(ddragon.findAll(getRequestedFor(urlEqualTo("/otro")))).isEmpty();
    }

    @Test
    void cortaUnCuerpoDeMasDe5Mb() {
        versiones("[\"16.24.1\"]");
        ddragon.stubFor(get(urlEqualTo(ITEMS))
                .willReturn(okJson("{\"relleno\":\"" + "x".repeat((int) TOPE) + "\"}")));

        fallaCon(Duration.ofSeconds(5), 200, "IOException");
    }

    @Test
    void elPlazoCortaUnCuerpoQueLlegaAGoteoYCubreLosDosPedidos() {
        versiones("[\"16.24.1\"]");
        ddragon.stubFor(get(urlEqualTo(ITEMS))
                .willReturn(okJson(recorte()).withChunkedDribbleDelay(20, 10_000)));

        long inicio = System.nanoTime();
        fallaCon(Duration.ofSeconds(1), 200, "PlazoAgotado");
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(4));

        // Ninguno de los dos pasa solo del plazo; juntos, sí.
        ddragon.stubFor(get(urlEqualTo("/api/versions.json"))
                .willReturn(okJson("[\"16.24.1\"]").withFixedDelay(700)));
        ddragon.stubFor(get(urlEqualTo(ITEMS)).willReturn(okJson(recorte()).withFixedDelay(700)));
        fallaCon(Duration.ofSeconds(1), null, "PlazoAgotado");
    }

    @Test
    void unaVersionRaraNoArmaNingunaUrl() {
        for (String cuerpo : new String[] {"[\"../../secreto\"]", "[\"16.24.1/../x\"]", "[\"16.24.1?a=b\"]",
                "[\"16.24.1\\n\"]", "[\"lolpatch_7.20\"]", "[16]", "[]", "{\"0\":\"16.24.1\"}"}) {
            ddragon.resetAll();
            versiones(cuerpo);

            fallaCon(Duration.ofSeconds(5), 200, "VersionInvalida");
            assertThat(ddragon.findAll(getRequestedFor(urlMatching(".*")))).as(cuerpo).hasSize(1);
        }
    }

    @Test
    void unErrorUnCuerpoIlegibleOUnCatalogoSinCompletosSonFallos() {
        ddragon.stubFor(get(urlEqualTo("/api/versions.json")).willReturn(aResponse().withStatus(503)));
        fallaCon(Duration.ofSeconds(5), 503, "EstadoHttp");

        versiones("[\"16.24.1\"]");
        ddragon.stubFor(get(urlEqualTo(ITEMS)).willReturn(okJson("{\"data\":{}}")));
        fallaCon(Duration.ofSeconds(5), 200, "CatalogoSinCompletos");
        ddragon.stubFor(get(urlEqualTo(ITEMS)).willReturn(okJson("[]")));
        fallaCon(Duration.ofSeconds(5), 200, "CatalogoInvalido");
        ddragon.stubFor(get(urlEqualTo(ITEMS)).willReturn(okJson("{cortado")));
        assertThatThrownBy(() -> descargar(Duration.ofSeconds(5))).isInstanceOf(CatalogoItemsCliente.Fallo.class);
    }

    @Test
    void laUrlBaseSoloAdmiteDataDragonOLocalhost() {
        try (var fabrica = Validation.buildDefaultValidatorFactory()) {
            var validador = fabrica.getValidator();
            for (String buena : new String[] {"https://ddragon.leagueoflegends.com", "http://localhost:8089"}) {
                assertThat(validador.validateValue(ItemsProperties.class, "urlBase", buena)).isEmpty();
            }
            for (String mala : new String[] {"http://ddragon.leagueoflegends.com",
                    "https://ddragon.leagueoflegends.com.ejemplo.com", "https://ejemplo.com",
                    "https://ddragon.leagueoflegends.com@ejemplo.com", "http://localhost.ejemplo.com:80",
                    "http://localhost:80/x", "https://ddragon.leagueoflegends.com/"}) {
                assertThat(validador.validateValue(ItemsProperties.class, "urlBase", mala)).as(mala).isNotEmpty();
            }
        }
    }
}
