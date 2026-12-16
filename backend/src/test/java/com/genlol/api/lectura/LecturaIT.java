package com.genlol.api.lectura;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.ingesta.PartidasDePruebaPublicas;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** API REST de lectura (KAN-20), de punta a punta: HTTP real, base real y Riot falso. */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LecturaIT {

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void riotFalso(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.backoff-inicial", () -> "1ms");
        registro.add("genlol.riot.cliente.backoff-maximo", () -> "5ms");
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        registro.add("genlol.riot.cliente.fallas-para-abrir-circuito", () -> "1000");
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    private HttpResponse<String> pedir(String ruta) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + ruta)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode ok(String ruta) throws Exception {
        var respuesta = pedir(ruta);
        assertThat(respuesta.statusCode()).as(respuesta.body()).isEqualTo(200);
        assertThat(respuesta.headers().firstValue("Cache-Control")).hasValue("no-store");
        return json.readTree(respuesta.body());
    }

    private JsonNode problema(String ruta, int estado) throws Exception {
        var respuesta = pedir(ruta);
        assertThat(respuesta.statusCode()).as(respuesta.body()).isEqualTo(estado);
        assertThat(respuesta.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).contains("problem+json"));
        return json.readTree(respuesta.body());
    }

    /** Prepara en Riot falso un Perfil con sus Partidas: cada una = {id, cola, quien abandona o -1, remake}. */
    private void enRiot(String nombre, String puuid, Object[]... partidas) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        String ids = Arrays.stream(partidas).map(p -> "\"" + p[0] + "\"").collect(Collectors.joining(","));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson("[" + ids + "]")));
        long inicio = 1_765_000_000_000L;
        for (Object[] p : partidas) {
            String cuerpo = PartidasDePruebaPublicas.jsonVariado((String) p[0], puuid, (Integer) p[1], (Integer) p[2])
                    .replace("\"gameStartTimestamp\":1767225600000", "\"gameStartTimestamp\":" + (inicio -= 3_600_000));
            if (p.length > 3 && (Boolean) p[3]) {
                cuerpo = cuerpo.replace("\"gameEndedInEarlySurrender\":false", "\"gameEndedInEarlySurrender\":true")
                        .replace("\"gameDuration\":1800", "\"gameDuration\":200");
            }
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + p[0])).willReturn(okJson(cuerpo)));
        }
    }

    private static Object[] partida(String id, int cola, int abandona, boolean remake) {
        return new Object[] {id, cola, abandona, remake};
    }

    @Test
    void unPerfilNuevoSeImportaYDevuelveSuPrimeraPaginaSinDatosInternos() throws Exception {
        enRiot("Lector", "puuid-lector", partida("LA2_81000", 420, -1, false), partida("LA2_81001", 420, -1, false));

        JsonNode perfil = ok("/perfiles/la2/Lector-LAS");

        assertThat(perfil.get("nombre").asString()).isEqualTo("Lector");
        assertThat(perfil.get("region").asString()).isEqualTo("la2");
        assertThat(perfil.get("ultimaActualizacion").isNull()).isFalse();
        assertThat(perfil.get("historial").get("items").size()).isEqualTo(2);
        assertThat(perfil.toString()).doesNotContain("puuid").doesNotContain("perfilId");
    }

    @Test
    void unPerfilYaGuardadoNoVuelveAConsultarARiot() throws Exception {
        enRiot("Guardado", "puuid-guardado", partida("LA2_82000", 420, -1, false));
        ok("/perfiles/la2/Guardado-LAS");

        ok("/perfiles/la2/GUARDADO-las");

        riot.verify(1, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Guardado/LAS")));
    }

    @Test
    void buscarElMismoRiotIdConOtraRegionNoMudaElPerfil() throws Exception {
        enRiot("Mudanza", "puuid-mudanza", partida("LA2_86000", 420, -1, false));
        ok("/perfiles/la2/Mudanza-LAS");

        JsonNode otraRegion = ok("/perfiles/euw1/Mudanza-LAS");

        assertThat(otraRegion.get("region").asString()).isEqualTo("la2");
        assertThat(ok("/perfiles/la2/Mudanza-LAS").get("region").asString()).isEqualTo("la2");
        assertThat(jdbc.queryForObject("SELECT region_codigo FROM perfil WHERE puuid = 'puuid-mudanza'", String.class))
                .isEqualTo("la2");
    }

    @Test
    void elHistorialNoImportaUnPerfilQueNoEstaGuardado() throws Exception {
        enRiot("SinGuardar", "puuid-sin-guardar", partida("LA2_87000", 420, -1, false));

        assertThat(problema("/perfiles/la2/SinGuardar-LAS/partidas", 404).get("codigo").asString())
                .isEqualTo("PERFIL_NO_ENCONTRADO");

        riot.verify(0, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-riot-id/SinGuardar/LAS")));
    }

    @Test
    void losErroresDeSpringTambienTraenCodigo() throws Exception {
        assertThat(problema("/perfiles/la2/Alguien-LAS/partidas?pagina=abc", 400).get("codigo").asString())
                .isEqualTo("PARAMETRO_INVALIDO");
        assertThat(problema("/no-existe", 404).get("codigo").asString()).isEqualTo("RECURSO_NO_ENCONTRADO");
    }

    @Test
    void unRiotIdInexistenteDa404ConCodigoEstable() throws Exception {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Nadie/LAS")).willReturn(aResponse().withStatus(404)));

        assertThat(problema("/perfiles/la2/Nadie-LAS", 404).get("codigo").asString()).isEqualTo("PERFIL_NO_ENCONTRADO");
        assertThat(problema("/perfiles/la2/Nadie-LAS/partidas", 404).get("codigo").asString()).isEqualTo("PERFIL_NO_ENCONTRADO");
    }

    @Test
    void unFalloDeRiotDa502() throws Exception {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Caido/LAS")).willReturn(aResponse().withStatus(500)));

        JsonNode error = problema("/perfiles/la2/Caido-LAS", 502);

        assertThat(error.get("codigo").asString()).isEqualTo("RIOT_NO_DISPONIBLE");
        assertThat(error.toString()).doesNotContain("Exception").doesNotContain("riotgames");
    }

    @Test
    void elHistorialSePaginaDeLaMasNuevaALaMasViejaYSoloTraeNotaYPuesto() throws Exception {
        enRiot("Paginas", "puuid-paginas", partida("LA2_83000", 420, -1, false), partida("LA2_83001", 420, -1, false),
                partida("LA2_83002", 420, -1, false));
        ok("/perfiles/la2/Paginas-LAS");

        JsonNode primera = ok("/perfiles/la2/Paginas-LAS/partidas?tamano=2");
        JsonNode segunda = ok("/perfiles/la2/Paginas-LAS/partidas?pagina=1&tamano=2");

        assertThat(primera.get("hayMas").asBoolean()).isTrue();
        assertThat(StreamSupport.stream(primera.get("items").spliterator(), false).map(i -> i.get("id").asString()))
                .containsExactly("LA2_83000", "LA2_83001");
        assertThat(segunda.get("hayMas").asBoolean()).isFalse();
        assertThat(segunda.get("items").size()).isEqualTo(1);
        JsonNode fila = primera.get("items").get(0);
        assertThat(fila.get("estado").asString()).isEqualTo("EVALUADA");
        assertThat(fila.get("nota").isNumber()).isTrue();
        assertThat(fila.get("puesto").asInt()).isBetween(1, 10);
        assertThat(fila.has("desglose")).isFalse();
    }

    @Test
    void elDetalleTraeLosDiezParticipantesConNotaPuestoYDesglose() throws Exception {
        enRiot("Detalle", "puuid-detalle", partida("LA2_84000", 420, -1, false));
        ok("/perfiles/la2/Detalle-LAS");

        JsonNode detalle = ok("/partidas/LA2_84000");

        assertThat(detalle.get("versionFormula").asString()).isEqualTo("v1");
        assertThat(detalle.get("marcada").asBoolean()).isFalse();
        JsonNode participantes = detalle.get("participantes");
        assertThat(participantes.size()).isEqualTo(10);
        // Ordenados por Puesto, cada uno con las 7 métricas de su Desglose.
        for (int i = 0; i < 10; i++) {
            assertThat(participantes.get(i).get("puesto").asInt()).isEqualTo(i + 1);
            assertThat(participantes.get(i).get("desglose").size()).isEqualTo(7);
        }
        assertThat(participantes.get(0).get("desglose").get(0).has("referencia")).isTrue();
        assertThat(detalle.toString()).doesNotContain("puuid");
    }

    @Test
    void elDetalleExponeElBenchmarkDeLas7MetricasConTierYRespaldo() throws Exception {
        enRiot("Bench", "puuid-bench", partida("LA2_84500", 420, -1, false));
        ok("/perfiles/la2/Bench-LAS");
        long perfil = jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = 'puuid-bench'", Long.class);
        String rol = jdbc.queryForObject("""
                SELECT x.rol FROM participante x JOIN partida p ON p.id = x.partida_id
                 WHERE x.perfil_id = ? AND p.riot_id = 'LA2_84500'""", String.class, perfil);
        jdbc.update("""
                INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas, registrado_en)
                VALUES (?, 420, 'CHALLENGER', NULL, 900, 100, 50, '2020-03-01Z')""", perfil);
        // Tier con muestras suficientes (promedio 2,5) salvo VISION, con 5 muestras: esa cae al promedio del Rol.
        for (String metrica : List.of("KDA", "PARTICIPACION_KILLS", "PORCENTAJE_DANO", "ORO_POR_MINUTO",
                "CS_POR_MINUTO", "VISION", "OBJETIVOS")) {
            int cantidad = metrica.equals("VISION") ? 5 : 20;
            jdbc.update("""
                    INSERT INTO benchmark_tier_rol (tier_codigo, rol_codigo, metrica_codigo, suma, cantidad)
                    VALUES ('CHALLENGER', ?, ?, ?, ?)
                    ON CONFLICT (tier_codigo, rol_codigo, metrica_codigo) DO UPDATE SET suma = EXCLUDED.suma, cantidad = EXCLUDED.cantidad""",
                    rol, metrica, 2.5 * cantidad, cantidad);
        }

        JsonNode detalle = ok("/partidas/LA2_84500");

        JsonNode propio = null;
        for (JsonNode p : detalle.get("participantes")) {
            if ("Bench".equals(p.get("nombre").asString())) {
                propio = p;
            }
        }
        assertThat(propio).isNotNull();
        JsonNode benchmark = propio.get("benchmark");
        assertThat(benchmark.get("tier").asString()).isEqualTo("CHALLENGER");
        assertThat(benchmark.get("metricas").size()).isEqualTo(7);
        for (JsonNode m : benchmark.get("metricas")) {
            assertThat(m.has("muestras")).isFalse();
            if (m.get("metrica").asString().equals("VISION")) {
                assertThat(m.get("respaldo").asBoolean()).isTrue();
            } else {
                assertThat(m.get("respaldo").asBoolean()).isFalse();
                assertThat(m.get("promedio").asDouble()).isEqualTo(2.5);
            }
        }
        // Los demás Participantes no tienen rango: tier nulo y promedio global del Rol.
        for (JsonNode p : detalle.get("participantes")) {
            if (!"Bench".equals(p.get("nombre").asString())) {
                assertThat(p.get("benchmark").get("tier").isNull()).isTrue();
            }
        }
    }

    @Test
    void elDetalleTraeLosRasgosDeEstiloDeCadaParticipanteSinPuuid() throws Exception {
        enRiot("Estilo", "puuid-estilo", partida("LA2_88000", 420, -1, false));
        ok("/perfiles/la2/Estilo-LAS");
        // El consultado pasa a un personaje propio con una media conocida de "muere poco": muere 10 en
        // 30 min (0,333 por minuto) contra una media de 0,1667, el doble.
        jdbc.update("""
                UPDATE participante SET campeon_id = 5555
                 WHERE perfil_id = (SELECT id FROM perfil WHERE puuid = 'puuid-estilo')
                   AND partida_id = (SELECT id FROM partida WHERE riot_id = 'LA2_88000')""");
        jdbc.update("INSERT INTO rasgo_media VALUES (5555, 'TOP', 'MUERTES', ?, 20)", 20 * (5.0 / 30));

        JsonNode participantes = ok("/partidas/LA2_88000").get("participantes");

        for (JsonNode p : participantes) {
            JsonNode rasgos = p.get("rasgos");
            assertThat(rasgos.get("estado").asString()).isIn("CLASIFICADO", "SIN_DATOS");
            assertThat(rasgos.get("fortalezas").isArray()).isTrue();
            assertThat(rasgos.get("puntosDebiles").isArray()).isTrue();
        }
        JsonNode rasgos = StreamSupport.stream(participantes.spliterator(), false)
                .filter(p -> p.get("campeonId").asInt() == 5555).findFirst().orElseThrow().get("rasgos");
        assertThat(rasgos.get("estado").asString()).isEqualTo("CLASIFICADO");
        assertThat(rasgos.get("fortalezas").size()).isZero();
        // Muere el doble que la media: Punto débil, con la diferencia orientada en negativo.
        assertThat(rasgos.get("puntosDebiles").size()).isEqualTo(1);
        JsonNode muertes = rasgos.get("puntosDebiles").get(0);
        assertThat(muertes.get("rasgo").asString()).isEqualTo("MUERTES");
        assertThat(muertes.get("valor").decimalValue()).isEqualByComparingTo("0.333");
        assertThat(muertes.get("media").decimalValue()).isEqualByComparingTo("0.167");
        assertThat(muertes.get("diferenciaPorcentual").decimalValue()).isEqualByComparingTo("-100.0");
        assertThat(muertes.get("muestra").asLong()).isEqualTo(20);
        assertThat(participantes.toString()).doesNotContain("puuid");
    }

    @Test
    void unaPartidaSinClasificablesRespondeSinDatosEnTodos() throws Exception {
        enRiot("Aram", "puuid-aram-estilo", partida("LA2_88001", 450, -1, false));
        ok("/perfiles/la2/Aram-LAS");

        for (JsonNode p : ok("/partidas/LA2_88001").get("participantes")) {
            assertThat(p.get("rasgos").get("estado").asString()).isEqualTo("SIN_DATOS");
            assertThat(p.get("rasgos").get("fortalezas").size()).isZero();
            assertThat(p.get("rasgos").get("puntosDebiles").size()).isZero();
        }
    }

    @Test
    void losRasgosPorPersonajeDeUnPerfilConPocasPartidasTienenLaMismaFormaSinRevelarCuantas() throws Exception {
        enRiot("Pocas", "puuid-pocas", partida("LA2_89000", 420, -1, false), partida("LA2_89001", 420, -1, false));
        ok("/perfiles/la2/Pocas-LAS");

        JsonNode conDos = ok("/perfiles/la2/Pocas-LAS/personajes/1/rasgos");
        JsonNode sinNinguna = ok("/perfiles/la2/Pocas-LAS/personajes/266/rasgos");

        for (JsonNode r : new JsonNode[] {conDos, sinNinguna}) {
            assertThat(r.get("estado").asString()).isEqualTo("DATOS_INSUFICIENTES");
            assertThat(r.get("rol").isNull()).isTrue();
            assertThat(r.get("partidasUsadas").asInt()).isZero();
            assertThat(r.get("fortalezas").size()).isZero();
            assertThat(r.get("puntosDebiles").size()).isZero();
        }
        assertThat(conDos.get("campeonId").asInt()).isEqualTo(1);
        // Dos Partidas o ninguna: misma respuesta salvo el personaje pedido.
        assertThat(((tools.jackson.databind.node.ObjectNode) conDos.deepCopy()).put("campeonId", 266)).isEqualTo(sinNinguna);
        assertThat(conDos.toString()).doesNotContain("puuid");
    }

    @Test
    void losRasgosPorPersonajeNoImportanYValidanLosParametros() throws Exception {
        assertThat(problema("/perfiles/la2/NoGuardado-LAS/personajes/1/rasgos", 404).get("codigo").asString())
                .isEqualTo("PERFIL_NO_ENCONTRADO");
        riot.verify(0, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-riot-id/NoGuardado/LAS")));
        for (String campeon : new String[] {"0", "-1", "abc", "123456", "01", "1.5"}) {
            problema("/perfiles/la2/NoGuardado-LAS/personajes/" + campeon + "/rasgos", 400);
        }
        problema("/perfiles/xx9/NoGuardado-LAS/personajes/1/rasgos", 400);
        problema("/perfiles/la2/SinTag/personajes/1/rasgos", 400);
    }

    @Test
    void entradasMaliciosasEnLosRasgosPorPersonajeSeRechazanSinEcoNiDetallesInternos() throws Exception {
        String[] campeones = {"1%27%20OR%20%271%27%3D%271", "1%3BDROP%20TABLE%20perfil", "..%2F..%2Fetc",
                "1%00", "%3Cscript%3E"};
        for (String campeon : campeones) {
            sinEcoNiInternos("/perfiles/la2/Malicioso-LAS/personajes/" + campeon + "/rasgos", "DROP", "script", "etc");
        }
        String[] riotIds = {"%27%20OR%201%3D1--LAS", "..%2F..%2Fadmin-LAS", "%3Cscript%3E-LAS"};
        for (String riotId : riotIds) {
            sinEcoNiInternos("/perfiles/la2/" + riotId + "/personajes/1/rasgos", "OR 1=1", "admin", "script");
        }
        // Un Perfil que no existe: 404 sin repetir el Riot ID pedido.
        sinEcoNiInternos("/perfiles/la2/NadieAca-LAS/personajes/1/rasgos", "NadieAca");
        assertThat(problema("/perfiles/la2/NadieAca-LAS/personajes/1/rasgos", 404).get("codigo").asString())
                .isEqualTo("PERFIL_NO_ENCONTRADO");
    }

    /** 400 o 404 (si el servidor ni siquiera enruta), sin eco de la entrada ni stacktrace ni datos internos. */
    private void sinEcoNiInternos(String ruta, String... sinEco) throws Exception {
        var respuesta = pedir(ruta);
        assertThat(respuesta.statusCode()).as(ruta).isIn(400, 404);
        assertThat(respuesta.body()).as(ruta).doesNotContain("Exception").doesNotContain("at com.")
                .doesNotContain("puuid").doesNotContain("SELECT");
        for (String texto : sinEco) {
            assertThat(respuesta.body()).as(ruta).doesNotContainIgnoringCase(texto);
        }
    }

    @Test
    void marcadaRemakeYAramSeIdentificanConSuEstado() throws Exception {
        enRiot("Marcas", "puuid-marcas", partida("LA2_85000", 420, 3, false), partida("LA2_85001", 420, -1, true),
                partida("LA2_85002", 450, -1, false));
        ok("/perfiles/la2/Marcas-LAS");

        JsonNode marcada = ok("/partidas/LA2_85000");
        JsonNode remake = ok("/partidas/LA2_85001");
        JsonNode aram = ok("/partidas/LA2_85002");

        assertThat(marcada.get("marcada").asBoolean()).isTrue();
        JsonNode ultimo = marcada.get("participantes").get(9);
        assertThat(ultimo.get("estado").asString()).isEqualTo("ABANDONO");
        assertThat(ultimo.get("nota").isNull()).isTrue();
        assertThat(ultimo.get("desglose").size()).isZero();
        assertThat(remake.get("remake").asBoolean()).isTrue();
        assertThat(remake.get("participantes").get(0).get("estado").asString()).isEqualTo("REMAKE");
        assertThat(aram.get("participantes").get(0).get("estado").asString()).isEqualTo("COLA_NO_EVALUABLE");
        assertThat(aram.get("participantes").get(0).get("nota").isNull()).isTrue();
        JsonNode historial = ok("/perfiles/la2/Marcas-LAS/partidas").get("items");
        assertThat(historial.findValuesAsString("estado")).containsExactlyInAnyOrder("EVALUADA", "REMAKE", "COLA_NO_EVALUABLE");
        assertThat(StreamSupport.stream(historial.spliterator(), false)
                .filter(i -> i.get("id").asString().equals("LA2_85000")).findFirst().orElseThrow()
                .get("marcada").asBoolean()).isTrue();
    }

    @Test
    void losParametrosInvalidosDan400SinTocarARiot() throws Exception {
        assertThat(problema("/perfiles/xx9/Alguien-LAS", 400).get("codigo").asString()).isEqualTo("PARAMETRO_INVALIDO");
        assertThat(problema("/perfiles/la2/SinGuion", 400).get("codigo").asString()).isEqualTo("PARAMETRO_INVALIDO");
        problema("/perfiles/la2/Alguien-LAS/partidas?tamano=0", 400);
        problema("/perfiles/la2/Alguien-LAS/partidas?tamano=21", 400);
        problema("/perfiles/la2/Alguien-LAS/partidas?pagina=-1", 400);
        problema("/perfiles/la2/Alguien-LAS/partidas?pagina=abc", 400);
        problema("/partidas/no-es-un-id", 400);
        assertThat(problema("/partidas/LA2_999999", 404).get("codigo").asString()).isEqualTo("PARTIDA_NO_ENCONTRADA");
        riot.verify(0, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Alguien/LAS")));
    }

    @Test
    void elContratoQuedaDocumentadoEnOpenApi() throws Exception {
        JsonNode contrato = json.readTree(pedir("/v3/api-docs").body());

        assertThat(contrato.get("paths").has("/perfiles/{region}/{riotId}")).isTrue();
        assertThat(contrato.get("paths").has("/perfiles/{region}/{riotId}/partidas")).isTrue();
        assertThat(contrato.get("paths").has("/partidas/{id}")).isTrue();
        assertThat(contrato.get("paths").get("/perfiles/{region}/{riotId}/personajes/{campeonId}/rasgos").get("get")
                .get("responses").propertyNames()).contains("200", "400", "404");
        assertThat(contrato.get("paths").get("/partidas/{id}").get("get").get("responses").has("404")).isTrue();
        JsonNode esquemas = contrato.get("components").get("schemas");
        assertThat(esquemas.get("Participante").get("properties").has("rasgos")).isTrue();
        assertThat(esquemas.get("Rasgos").get("properties").has("estado")).isTrue();
        assertThat(esquemas.get("Rasgo").get("properties").has("diferenciaPorcentual")).isTrue();
    }

    @Test
    void elPerfilExponeIconoNivelRangoActualYRangosPorTemporada() throws Exception {
        enRiot("Rankeado", "puuid-rankeado", partida("LA2_89000", 420, -1, false));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/puuid-rankeado")).willReturn(okJson("""
                [{"queueType":"RANKED_SOLO_5x5","tier":"PLATINUM","rank":"III","leaguePoints":12,"wins":40,"losses":38}]""")));
        ok("/perfiles/la2/Rankeado-LAS");

        // Una temporada ya terminada con dos registros: el rango final es el último antes del fin.
        long id = jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = 'puuid-rankeado'", Long.class);
        jdbc.update("""
                INSERT INTO temporada (codigo, nombre, inicio, fin)
                VALUES ('TEST-PASADA', 'Temporada de prueba', '2020-01-01Z', '2020-06-01Z') ON CONFLICT DO NOTHING""");
        jdbc.update("""
                INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas, registrado_en)
                VALUES (?, 420, 'SILVER', 'I', 80, 10, 9, '2020-03-01Z'), (?, 420, 'GOLD', 'IV', 5, 20, 15, '2020-05-30Z'),
                       (?, 420, 'GOLD', 'III', 50, 25, 15, '2020-07-01Z')""", id, id, id);
        jdbc.update("UPDATE perfil SET icono_id = 4568, nivel_invocador = 312 WHERE id = ?", id);

        JsonNode perfil = ok("/perfiles/la2/Rankeado-LAS");

        assertThat(perfil.get("iconoId").asInt()).isEqualTo(4568);
        assertThat(perfil.get("nivel").asInt()).isEqualTo(312);
        assertThat(perfil.get("rangos")).singleElement().satisfies(r -> {
            assertThat(r.get("cola").get("id").asInt()).isEqualTo(420);
            assertThat(r.get("tier").asString()).isEqualTo("PLATINUM");
            assertThat(r.get("division").asString()).isEqualTo("III");
            assertThat(r.get("lp").asInt()).isEqualTo(12);
            assertThat(r.get("victorias").asInt()).isEqualTo(40);
        });
        assertThat(perfil.get("temporadas")).singleElement().satisfies(t -> {
            assertThat(t.get("temporada").asString()).isEqualTo("TEST-PASADA");
            assertThat(t.get("tier").asString()).isEqualTo("GOLD");
            assertThat(t.get("division").asString()).isEqualTo("IV");
            assertThat(t.get("lp").asInt()).isEqualTo(5);
        });
        assertThat(perfil.toString()).doesNotContain("puuid").doesNotContain("perfilId");
    }

    @Test
    void sinRegistrosLasListasDeRangoVienenVaciasYUnaTemporadaSinRegistrosNoAparece() throws Exception {
        enRiot("SinRango", "puuid-sin-rango", partida("LA2_89100", 420, -1, false));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/puuid-sin-rango")).willReturn(okJson("[]")));
        jdbc.update("""
                INSERT INTO temporada (codigo, nombre, inicio, fin)
                VALUES ('TEST-VACIA', 'Temporada sin registros', '2019-01-01Z', '2019-06-01Z') ON CONFLICT DO NOTHING""");

        JsonNode perfil = ok("/perfiles/la2/SinRango-LAS");

        assertThat(perfil.get("rangos").isArray()).isTrue();
        assertThat(perfil.get("rangos")).isEmpty();
        assertThat(perfil.get("temporadas")).isEmpty();
        assertThat(perfil.get("iconoId").isNull()).isTrue();
    }

    /** Lleva las Partidas a la temporada en curso (las de prueba son de 2025). */
    private void enLaTemporadaEnCurso(String... ids) {
        for (String id : ids) {
            jdbc.update("UPDATE partida SET inicio = now() - interval '1 day' WHERE riot_id = ?", id);
        }
    }

    @Test
    void elResumenTraeCampeonesYJugasteConDeLaTemporadaEnCursoConFiltroDeCola() throws Exception {
        enRiot("Resumido", "puuid-resumido", partida("LA2_89200", 420, -1, false), partida("LA2_89201", 420, -1, false),
                partida("LA2_89202", 440, -1, false), partida("LA2_89203", 450, -1, false),
                partida("LA2_89204", 420, -1, false));
        ok("/perfiles/la2/Resumido-LAS");
        // LA2_89204 queda en 2025: fuera de la temporada en curso.
        enLaTemporadaEnCurso("LA2_89200", "LA2_89201", "LA2_89202", "LA2_89203");
        jdbc.update("""
                UPDATE participante SET campeon_id = 2
                 WHERE partida_id = (SELECT id FROM partida WHERE riot_id = 'LA2_89202')
                   AND perfil_id = (SELECT id FROM perfil WHERE puuid = 'puuid-resumido')""");
        // El mismo compañero (J1) en dos Partidas, y un rival repetido que no cuenta.
        jdbc.update("""
                UPDATE participante SET perfil_id = (SELECT id FROM perfil WHERE puuid = 'la2-89200-j1')
                 WHERE perfil_id = (SELECT id FROM perfil WHERE puuid = 'la2-89201-j1')""");
        jdbc.update("""
                UPDATE participante SET perfil_id = (SELECT id FROM perfil WHERE puuid = 'la2-89200-j7')
                 WHERE perfil_id = (SELECT id FROM perfil WHERE puuid = 'la2-89201-j7')""");
        riot.resetRequests();

        JsonNode todas = ok("/perfiles/la2/Resumido-LAS/resumen");
        JsonNode solo = ok("/perfiles/la2/Resumido-LAS/resumen?cola=420");
        JsonNode flex = ok("/perfiles/la2/Resumido-LAS/resumen?cola=440");

        assertThat(todas.get("campeones")).hasSize(2);
        JsonNode masJugado = todas.get("campeones").get(0);
        assertThat(masJugado.get("campeonId").asInt()).isEqualTo(1);
        assertThat(masJugado.get("partidas").asInt()).isEqualTo(3);
        assertThat(masJugado.get("victorias").asInt()).isEqualTo(3);
        assertThat(masJugado.get("winrate").decimalValue()).isEqualByComparingTo("100");
        assertThat(masJugado.get("kda").decimalValue()).isEqualByComparingTo("0");
        assertThat(masJugado.get("notaPromedio").isNumber()).isTrue();
        assertThat(todas.get("campeones").get(1).get("campeonId").asInt()).isEqualTo(2);
        assertThat(todas.get("jugasteCon")).singleElement().satisfies(c -> {
            assertThat(c.get("nombre").asString()).isEqualTo("J1");
            assertThat(c.get("etiqueta").asString()).isEqualTo("LAS");
            assertThat(c.get("partidas").asInt()).isEqualTo(2);
            assertThat(c.get("winrate").decimalValue()).isEqualByComparingTo("100");
        });
        assertThat(solo.get("campeones")).singleElement()
                .satisfies(c -> assertThat(c.get("partidas").asInt()).isEqualTo(2));
        assertThat(solo.get("jugasteCon")).hasSize(1);
        assertThat(flex.get("campeones")).singleElement()
                .satisfies(c -> assertThat(c.get("campeonId").asInt()).isEqualTo(2));
        assertThat(flex.get("jugasteCon")).isEmpty();
        assertThat(todas.toString()).doesNotContain("puuid").doesNotContain("perfilId");
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    @Test
    void elResumenTraeCsYKdaPromedioPorPartidaYCsPorMinutoSinDividirPorCero() throws Exception {
        enRiot("Farmero", "puuid-farmero", partida("LA2_89600", 420, -1, false), partida("LA2_89601", 420, -1, false),
                partida("LA2_89602", 420, -1, true), partida("LA2_89603", 420, -1, false),
                partida("LA2_89604", 440, -1, false));
        ok("/perfiles/la2/Farmero-LAS");
        enLaTemporadaEnCurso("LA2_89600", "LA2_89601", "LA2_89602", "LA2_89603", "LA2_89604");
        // Campeón 1: 150 y 160 CS en 20 y 30 minutos; el Remake (LA2_89602) no cuenta. Campeón 2: duración 0.
        fijar("LA2_89600", 1, 150, 1200, 6, 3, 9);
        fijar("LA2_89601", 1, 160, 1800, 8, 5, 6);
        fijar("LA2_89602", 1, 999, 300, 30, 0, 30);
        fijar("LA2_89603", 2, 0, 0, 1, 1, 1);
        // Flex, mismo campeón: no entra en el promedio de Solo/Duo.
        fijar("LA2_89604", 1, 400, 600, 20, 0, 20);

        JsonNode campeones = ok("/perfiles/la2/Farmero-LAS/resumen?cola=420").get("campeones");

        assertThat(campeones).hasSize(2);
        JsonNode uno = campeones.get(0);
        assertThat(uno.get("campeonId").asInt()).isEqualTo(1);
        assertThat(uno.get("partidas").asInt()).isEqualTo(2);
        assertThat(uno.get("csPromedio").decimalValue()).isEqualByComparingTo("155");
        assertThat(uno.get("csPorMinuto").decimalValue()).isEqualByComparingTo("6.2");
        assertThat(uno.get("asesinatosPromedio").decimalValue()).isEqualByComparingTo("7");
        assertThat(uno.get("muertesPromedio").decimalValue()).isEqualByComparingTo("4");
        assertThat(uno.get("asistenciasPromedio").decimalValue()).isEqualByComparingTo("7.5");
        // Los campos de antes siguen.
        assertThat(uno.get("kda").decimalValue()).isEqualByComparingTo("3.63");
        assertThat(uno.has("winrate")).isTrue();
        assertThat(uno.has("notaPromedio")).isTrue();
        assertThat(campeones.get(1).get("csPorMinuto").isNull()).isTrue();
        assertThat(campeones.get(1).get("csPromedio").decimalValue()).isEqualByComparingTo("0");
        assertThat(campeones.toString()).doesNotContain("puuid").doesNotContain("perfilId").doesNotContain("Farmero");
    }

    /** Campeón, CS, duración y K/D/A del Perfil "Farmero" en una Partida. */
    private void fijar(String partida, int campeon, int cs, int duracion, int asesinatos, int muertes, int asistencias) {
        jdbc.update("UPDATE partida SET duracion_segundos = ? WHERE riot_id = ?", duracion, partida);
        jdbc.update("""
                UPDATE participante SET campeon_id = ?, cs = ?, asesinatos = ?, muertes = ?, asistencias = ?
                 WHERE partida_id = (SELECT id FROM partida WHERE riot_id = ?)
                   AND perfil_id = (SELECT id FROM perfil WHERE puuid = 'puuid-farmero')""",
                campeon, cs, asesinatos, muertes, asistencias, partida);
    }

    @Test
    void laFormaRecienteUsaLasUltimasEvaluablesConNota() throws Exception {
        enRiot("Formado", "puuid-formado", partida("LA2_89300", 420, -1, false), partida("LA2_89301", 440, -1, false),
                partida("LA2_89302", 450, -1, false), partida("LA2_89303", 420, -1, true),
                partida("LA2_89304", 420, 0, false));
        ok("/perfiles/la2/Formado-LAS");

        JsonNode forma = ok("/perfiles/la2/Formado-LAS").get("forma");

        // Cuentan Solo/Duo y Flex; no ARAM, ni el Remake, ni la Partida en la que abandonó (sin Nota).
        assertThat(forma.get("partidas").asInt()).isEqualTo(2);
        assertThat(forma.get("victorias").asInt()).isEqualTo(2);
        assertThat(forma.get("winrate").decimalValue()).isEqualByComparingTo("100");
        assertThat(forma.get("notaPromedio").isNumber()).isTrue();
        assertThat(forma.get("puestoPromedio").decimalValue().doubleValue()).isBetween(1.0, 10.0);
    }

    @Test
    void sinPartidasEvaluablesLaFormaVieneEnCeroYElResumenVacio() throws Exception {
        enRiot("Aramero", "puuid-aramero", partida("LA2_89400", 450, -1, false));
        ok("/perfiles/la2/Aramero-LAS");
        enLaTemporadaEnCurso("LA2_89400");

        JsonNode forma = ok("/perfiles/la2/Aramero-LAS").get("forma");
        JsonNode flex = ok("/perfiles/la2/Aramero-LAS/resumen?cola=440");

        assertThat(forma.get("partidas").asInt()).isZero();
        assertThat(forma.get("winrate").isNull()).isTrue();
        assertThat(forma.get("notaPromedio").isNull()).isTrue();
        assertThat(flex.get("campeones")).isEmpty();
        assertThat(flex.get("jugasteCon")).isEmpty();
    }

    @Test
    void laSerieDeLpVieneOrdenadaYLimitadaALaVentanaYLaCola() throws Exception {
        enRiot("Escalador", "puuid-escalador", partida("LA2_89500", 420, -1, false));
        ok("/perfiles/la2/Escalador-LAS");
        long id = jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = 'puuid-escalador'", Long.class);
        jdbc.update("""
                INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas, registrado_en)
                VALUES (?, 420, 'SILVER', 'I', 90, 10, 9, now() - interval '40 days'),
                       (?, 420, 'GOLD', 'IV', 10, 12, 9, now() - interval '1 day'),
                       (?, 420, 'SILVER', 'I', 70, 11, 9, now() - interval '10 days'),
                       (?, 440, 'BRONZE', 'II', 30, 3, 4, now() - interval '2 days')""", id, id, id, id);
        riot.resetRequests();

        JsonNode treinta = ok("/perfiles/la2/Escalador-LAS/lp");
        JsonNode siete = ok("/perfiles/la2/Escalador-LAS/lp?cola=420&dias=7");
        JsonNode flex = ok("/perfiles/la2/Escalador-LAS/lp?cola=440&dias=30");

        assertThat(treinta).hasSize(2);
        assertThat(treinta.get(0).get("lp").asInt()).isEqualTo(70);
        assertThat(treinta.get(1).get("tier").asString()).isEqualTo("GOLD");
        assertThat(treinta.get(1).get("division").asString()).isEqualTo("IV");
        assertThat(treinta.get(1).get("fecha").asString()).isNotBlank();
        assertThat(siete).singleElement().satisfies(p -> assertThat(p.get("tier").asString()).isEqualTo("GOLD"));
        assertThat(flex).singleElement().satisfies(p -> assertThat(p.get("tier").asString()).isEqualTo("BRONZE"));
        assertThat(ok("/perfiles/la2/Escalador-LAS/lp?dias=1")).isEmpty();
        assertThat(ok("/perfiles/la2/Escalador-LAS/lp?cola=420&dias=30")).hasSize(2);
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    @Test
    void elResumenYLaSerieValidanLosParametrosYNoImportan() throws Exception {
        for (String ruta : new String[] {"/resumen?cola=1700", "/resumen?cola=abc", "/resumen?cola=420%27", "/lp?cola=450",
                "/lp?dias=0", "/lp?dias=2", "/lp?dias=90", "/lp?dias=99999", "/lp?dias=abc",
                "/lp?cola=420&dias=-5"}) {
            assertThat(problema("/perfiles/la2/Alguien-LAS" + ruta, 400).get("codigo").asString()).as(ruta)
                    .isEqualTo("PARAMETRO_INVALIDO");
        }
        assertThat(problema("/perfiles/la2/NoGuardado-LAS/resumen", 404).get("codigo").asString())
                .isEqualTo("PERFIL_NO_ENCONTRADO");
        assertThat(problema("/perfiles/la2/NoGuardado-LAS/lp", 404).get("codigo").asString())
                .isEqualTo("PERFIL_NO_ENCONTRADO");
        riot.verify(0, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-riot-id/NoGuardado/LAS")));
        riot.verify(0, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Alguien/LAS")));
    }

    // --- KAN-46: filtros, paginación y duos ------------------------------------------------

    @Autowired
    javax.sql.DataSource dataSource;

    private static List<String> ids(JsonNode pagina) {
        return StreamSupport.stream(pagina.get("items").spliterator(), false).map(i -> i.get("id").asString()).toList();
    }

    @Test
    void elHistorialFiltraPorColaCampeonYRolPorSeparadoYCombinados() throws Exception {
        enRiot("Filtros", "puuid-filtros", partida("LA2_90000", 420, -1, false), partida("LA2_90001", 440, -1, false),
                partida("LA2_90002", 440, -1, false), partida("LA2_90003", 450, -1, false));
        ok("/perfiles/la2/Filtros-LAS");
        // Base de Testcontainers: se varía campeón y Rol del buscado en dos Partidas.
        jdbc.update("""
                UPDATE participante x SET campeon_id = 103, rol = 'MIDDLE' FROM partida p, perfil f
                 WHERE p.id = x.partida_id AND f.id = x.perfil_id AND f.puuid = 'puuid-filtros'
                   AND p.riot_id IN ('LA2_90001', 'LA2_90003')""");
        String base = "/perfiles/la2/Filtros-LAS/partidas";

        assertThat(ids(ok(base + "?cola=440"))).containsExactly("LA2_90001", "LA2_90002");
        assertThat(ids(ok(base + "?campeon=103"))).containsExactly("LA2_90001", "LA2_90003");
        assertThat(ids(ok(base + "?rol=MIDDLE"))).containsExactly("LA2_90001", "LA2_90003");
        assertThat(ids(ok(base + "?cola=440&campeon=103&rol=MIDDLE"))).containsExactly("LA2_90001");
        JsonNode vacia = ok(base + "?cola=420&campeon=103");
        assertThat(vacia.get("items").size()).isZero();
        assertThat(vacia.get("hayMas").asBoolean()).isFalse();
    }

    @Test
    void cadaPartidaTraeLosDiezParticipantesConDuoYLasMetricasDeLaFila() throws Exception {
        // A y B: "puuid-duo" juega en el equipo del buscado (j1) y "puuid-rival" en el otro (j6). C: ninguno.
        enRiot("Duos", "puuid-duos", partida("LA2_91000", 420, -1, false), partida("LA2_91001", 420, -1, false),
                partida("LA2_91002", 420, -1, false));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_91000")).willReturn(okJson(
                PartidasDePruebaPublicas.jsonVariado("LA2_91000", "puuid-duos", 420, -1)
                        .replace("\"puuid\":\"la2-91000-j1\"", "\"puuid\":\"puuid-duo\"")
                        .replace("\"puuid\":\"la2-91000-j6\"", "\"puuid\":\"puuid-rival\""))));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_91001")).willReturn(okJson(
                PartidasDePruebaPublicas.jsonVariado("LA2_91001", "puuid-duos", 420, -1)
                        .replace("\"gameStartTimestamp\":1767225600000", "\"gameStartTimestamp\":1767000000000")
                        .replace("\"puuid\":\"la2-91001-j1\"", "\"puuid\":\"puuid-duo\"")
                        .replace("\"puuid\":\"la2-91001-j6\"", "\"puuid\":\"puuid-rival\""))));
        ok("/perfiles/la2/Duos-LAS");

        var respuesta = pedir("/perfiles/la2/Duos-LAS/partidas");
        assertThat(respuesta.body()).doesNotContain("puuid").doesNotContain("perfilId").doesNotContain("tier");
        JsonNode pagina = json.readTree(respuesta.body());
        for (JsonNode fila : pagina.get("items")) {
            JsonNode participantes = fila.get("participantes");
            assertThat(participantes.size()).isEqualTo(10);
            boolean conDuo = !fila.get("id").asString().equals("LA2_91002");
            for (JsonNode p : participantes) {
                // El buscado figura con su Riot ID ("Duos"); su compañero de A y B es "J1".
                boolean esperado = conDuo && (p.get("nombre").asString().equals("Duos") || p.get("nombre").asString().equals("J1"));
                assertThat(p.get("duo").asBoolean()).as(fila.get("id") + " " + p).isEqualTo(esperado);
                assertThat(p.has("campeonId") && p.has("equipo") && p.has("etiqueta")).isTrue();
            }
            // Partida sin datos de KAN-45: ítems vacíos y el resto nulo, sin error.
            assertThat(fila.get("items").size()).isEqualTo(7);
            assertThat(StreamSupport.stream(fila.get("items").spliterator(), false)).allMatch(JsonNode::isNull);
            assertThat(fila.get("hechizo1").isNull()).isTrue();
            assertThat(fila.get("runaPrincipal").isNull()).isTrue();
            // Buscado = j0: 0 kills, 100 CS en 30 min; su equipo hizo 0+1+2+3+4 = 10 kills.
            assertThat(fila.get("csPorMinuto").decimalValue()).isEqualByComparingTo("3.3");
            assertThat(fila.get("kp").decimalValue()).isEqualByComparingTo("0.0");
            assertThat(fila.get("dano").asInt()).isEqualTo(10000);
        }
    }

    @Test
    void laPaginacionEsEstableYTopeaEnVeinte() throws Exception {
        Object[][] partidas = new Object[5][];
        for (int i = 0; i < 5; i++) {
            partidas[i] = partida("LA2_9200" + i, 420, -1, false);
        }
        enRiot("Estable", "puuid-estable", partidas);
        ok("/perfiles/la2/Estable-LAS");
        String base = "/perfiles/la2/Estable-LAS/partidas?tamano=2&pagina=";

        List<String> todas = new ArrayList<>();
        for (int pagina = 0; pagina < 3; pagina++) {
            todas.addAll(ids(ok(base + pagina)));
        }
        assertThat(todas).containsExactly("LA2_92000", "LA2_92001", "LA2_92002", "LA2_92003", "LA2_92004");
        assertThat(ids(ok(base + "0"))).isEqualTo(todas.subList(0, 2));          // repetir da lo mismo
        assertThat(ok("/perfiles/la2/Estable-LAS/partidas").get("tamano").asInt()).isEqualTo(20);
    }

    @Test
    void losFiltrosYLaPaginacionInvalidosDan400SinEco() throws Exception {
        enRiot("Malos", "puuid-malos", partida("LA2_93000", 420, -1, false));
        ok("/perfiles/la2/Malos-LAS");
        String base = "/perfiles/la2/Malos-LAS/partidas";
        for (String consulta : new String[] {"?tamano=1000", "?cola=%27%3BDROP", "?cola=830", "?rol=XX", "?campeon=-1",
                "?campeon=abc", "?pagina=-1", "?pagina=501", "?pagina=%7B%22cursor%22%7D"}) {
            JsonNode p = problema(base + consulta, 400);
            assertThat(p.get("codigo").asString()).isEqualTo("PARAMETRO_INVALIDO");
            assertThat(p.toString()).doesNotContain("DROP").doesNotContain("SELECT").doesNotContain("cursor");
        }
    }

    @Test
    void elHistorialHaceLasMismasConsultasConUnaODiezPartidasPorPagina() throws Exception {
        Object[][] partidas = new Object[10][];
        for (int i = 0; i < 10; i++) {
            partidas[i] = partida("LA2_9400" + i, 420, -1, false);
        }
        enRiot("Consultas", "puuid-consultas", partidas);
        ok("/perfiles/la2/Consultas-LAS");
        long perfil = jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = 'puuid-consultas'", Long.class);
        int[] sentencias = {0};
        javax.sql.DataSource contador = (javax.sql.DataSource) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {javax.sql.DataSource.class}, (proxy, metodo, args) -> {
                    Object resultado = metodo.invoke(dataSource, args);
                    if (!metodo.getName().equals("getConnection")) {
                        return resultado;
                    }
                    java.sql.Connection real = (java.sql.Connection) resultado;
                    return java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                            new Class<?>[] {java.sql.Connection.class}, (p, m, a) -> {
                                if (m.getName().startsWith("prepare") || m.getName().equals("createStatement")) {
                                    sentencias[0]++;
                                }
                                return m.invoke(real, a);
                            });
                });
        var repositorio = new LecturaRepositorio(org.springframework.jdbc.core.simple.JdbcClient.create(contador));

        repositorio.historial(perfil, new Paginado(0, 1), FiltrosHistorial.NINGUNO);
        int conUna = sentencias[0];
        sentencias[0] = 0;
        var diez = repositorio.historial(perfil, new Paginado(0, 10), FiltrosHistorial.NINGUNO);

        assertThat(diez.items()).hasSize(10).allSatisfy(f -> assertThat(f.participantes()).hasSize(10));
        assertThat(sentencias[0]).isEqualTo(conUna).isLessThanOrEqualTo(4);
    }

    @Test
    void elHistorialConDuosSobreCientosDePartidasRespondeDentroDelPresupuesto() throws Exception {
        // 300 Partidas de una cola sin cantidad fija, con 10 jugadores de un grupo de 30 (muchos duos).
        jdbc.update("INSERT INTO cola (id, nombre, evaluable, jugadores) VALUES (9046, 'Cola KAN-46', false, NULL) "
                + "ON CONFLICT (id) DO NOTHING");
        jdbc.update("""
                INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta, ultima_actualizacion)
                SELECT 'kan46-' || n, 'la2', 'Carga' || n, 'LAS', CASE WHEN n = 0 THEN now() END
                  FROM generate_series(0, 29) n""");
        jdbc.update("""
                INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego)
                SELECT 'LA2_95' || lpad(n::text, 3, '0'), 'la2', 9046, now() - n * interval '1 hour', 1800, '16.1'
                  FROM generate_series(0, 299) n""");
        jdbc.update("""
                INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, asesinatos, muertes,
                    asistencias, cs, oro, dano_campeones, puntaje_vision, dano_objetivos, torres, dragones, barones)
                SELECT p.id, f.id, CASE WHEN j < 5 THEN 100 ELSE 200 END, 'TOP', 1 + j, j < 5, 2, 2, 2, 150, 9000,
                       12000, 20, 3000, 0, 0, 0
                  FROM partida p CROSS JOIN generate_series(0, 9) j
                  JOIN perfil f ON f.puuid = 'kan46-' || CASE WHEN j = 0 THEN 0
                                                          ELSE 1 + (j + substr(p.riot_id, 6)::int) % 29 END
                 WHERE p.riot_id LIKE 'LA2_95%'""");

        JsonNode pagina = ok("/perfiles/la2/Carga0-LAS/partidas");
        // El presupuesto se mide sobre la consulta (sin HTTP), para no depender de una CI lenta.
        long perfil = jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = 'kan46-0'", Long.class);
        var repositorio = new LecturaRepositorio(org.springframework.jdbc.core.simple.JdbcClient.create(dataSource));
        repositorio.historial(perfil, Paginado.primera(), FiltrosHistorial.NINGUNO);       // en caliente
        long inicio = System.nanoTime();
        repositorio.historial(perfil, Paginado.primera(), FiltrosHistorial.NINGUNO);
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        assertThat(pagina.get("items").size()).isEqualTo(20);
        assertThat(pagina.get("hayMas").asBoolean()).isTrue();
        assertThat(StreamSupport.stream(pagina.get("items").spliterator(), false)
                .flatMap(f -> StreamSupport.stream(f.get("participantes").spliterator(), false))
                .anyMatch(p -> p.get("duo").asBoolean())).isTrue();
        assertThat(ms).as("historial con duos en ms").isLessThan(1000);
    }

    // --- KAN-47: detalle con equipos, objetivos e ítems -------------------------------------

    @Test
    void elDetalleTraeLosDosEquiposConObjetivosYElEquipamientoDeCadaParticipante() throws Exception {
        enRiot("Equipos", "puuid-equipos", partida("LA2_96000", 420, -1, false));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_96000"))
                .willReturn(okJson(PartidasDePruebaPublicas.jsonCompleto("LA2_96000", "puuid-equipos"))));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_96000/timeline"))
                .willReturn(okJson(PartidasDePruebaPublicas.cronologia("LA2_96000", "puuid-equipos"))));
        ok("/perfiles/la2/Equipos-LAS");

        JsonNode detalle = ok("/partidas/LA2_96000");

        JsonNode equipos = detalle.get("equipos");
        assertThat(equipos.size()).isEqualTo(2);
        // jsonCompleto: cada jugador hace 1 kill; gana el 100 con 8 torres, 3 dragones y 1 barón.
        assertThat(equipos.get(0).toString()).isEqualTo(
                "{\"equipo\":100,\"gano\":true,\"asesinatos\":5,\"oro\":45000,\"torres\":8,\"inhibidores\":1,\"dragones\":3,"
                        + "\"heraldos\":1,\"barones\":1}");
        assertThat(equipos.get(1).get("gano").asBoolean()).isFalse();
        assertThat(equipos.get(1).get("torres").asInt()).isEqualTo(3);
        JsonNode participantes = detalle.get("participantes");
        assertThat(participantes.size()).isEqualTo(10);
        for (JsonNode p : participantes) {
            assertThat(p.get("items").toString()).isEqualTo("[3006,3031,null,6672,null,null,3340]");
            assertThat(p.get("hechizo1").asInt()).isEqualTo(4);
            assertThat(p.get("hechizo2").asInt()).isEqualTo(14);
            assertThat(p.get("runaPrincipal").asInt()).isEqualTo(8005);
            assertThat(p.get("estiloSecundario").asInt()).isEqualTo(8100);
            assertThat(p.get("nivelCampeon").asInt()).isEqualTo(16);
            assertThat(p.get("duo").asBoolean()).isFalse();
            assertThat(p.has("rasgos")).isTrue();
            // KAN-79: daño recibido, centinelas (colocadas, destruidas, de control) y nivel de invocador.
            assertThat(p.get("danoRecibido").asInt()).isEqualTo(15000);
            assertThat(p.get("centinelasColocadas").asInt()).isEqualTo(12);
            assertThat(p.get("centinelasDestruidas").asInt()).isEqualTo(3);
            assertThat(p.get("centinelasControl").asInt()).isEqualTo(2);
            assertThat(p.get("nivelInvocador").asInt()).isBetween(100, 109);
        }
        assertThat(equipos.get(1).get("oro").asInt()).isEqualTo(45000);
        // KAN-69: la build del que compró, con las compras y la venta en orden; la de los demás, sin eventos.
        List<JsonNode> conCompras = StreamSupport.stream(participantes.spliterator(), false)
                .filter(p -> p.get("build").get("compras").size() > 0).toList();
        assertThat(conCompras).singleElement().satisfies(p -> assertThat(p.get("build").toString()).isEqualTo(
                "{\"estiloPrincipal\":8000,\"runasPrincipales\":[8005,9111],\"runasSecundarias\":[8139],"
                        + "\"fragmentos\":[5005,5008,5001],\"compras\":[{\"segundo\":5,\"itemId\":1055,\"venta\":false},"
                        + "{\"segundo\":6,\"itemId\":2003,\"venta\":false},{\"segundo\":600,\"itemId\":2003,\"venta\":true}],"
                        + "\"habilidades\":[1,2]}"));
        assertThat(detalle.toString()).doesNotContain("puuid");
    }

    private void ligaFalsa(String cuerpo) {
        riot.stubFor(get(urlPathMatching("/lol/league/v4/entries/by-puuid/.*")).willReturn(okJson(cuerpo)));
    }

    private int llamadasALiga() {
        return riot.findAll(getRequestedFor(urlPathMatching("/lol/league/v4/entries/by-puuid/.*"))).size();
    }

    @Test
    void losRangosDeLaPartidaDevuelvenLosDiezSinPuuidYLaSegundaLlamadaNoPegaARiot() throws Exception {
        enRiot("Rangos", "puuid-rangos", partida("LA2_97000", 420, -1, false));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_97000"))
                .willReturn(okJson(PartidasDePruebaPublicas.jsonCompleto("LA2_97000", "puuid-rangos"))));
        ok("/perfiles/la2/Rangos-LAS");
        int antes = llamadasALiga();        // la del buscado al importar, que Riot falso no conocía
        ligaFalsa("""
                [{"queueType":"RANKED_FLEX_SR","tier":"SILVER","rank":"II","leaguePoints":5,"wins":3,"losses":3},
                 {"queueType":"RANKED_SOLO_5x5","tier":"GOLD","rank":"II","leaguePoints":42,"wins":40,"losses":38}]""");

        JsonNode rangos = ok("/partidas/LA2_97000/rangos");

        assertThat(rangos.size()).isEqualTo(10);
        for (JsonNode r : rangos) {
            assertThat(r.get("tier").asString()).isEqualTo("GOLD");
            assertThat(r.get("division").asString()).isEqualTo("II");
            assertThat(r.get("lp").asInt()).isEqualTo(42);
            assertThat(r.get("nivelInvocador").asInt()).isBetween(100, 109);
            assertThat(r.get("nombre").asString()).isNotEmpty();
        }
        assertThat(rangos.toString().toLowerCase()).doesNotContain("puuid");
        assertThat(llamadasALiga() - antes).isEqualTo(10);
        // Se registró para los 10 Perfiles (solo y flex), con el mismo dedupe que las búsquedas.
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM rango_registro r JOIN participante x ON x.perfil_id = r.perfil_id
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = 'LA2_97000' AND r.cola_id = 420""",
                Integer.class)).isEqualTo(10);

        assertThat(ok("/partidas/LA2_97000/rangos")).isEqualTo(rangos);
        assertThat(llamadasALiga() - antes).isEqualTo(10);
    }

    @Test
    void laPosicionIdentificaAlParticipanteEnElDetalleYEnLosRangosAunSinRiotId() throws Exception {
        enRiot("Posicion", "puuid-posicion", partida("LA2_97300", 420, -1, false));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_97300"))
                .willReturn(okJson(PartidasDePruebaPublicas.jsonCompleto("LA2_97300", "puuid-posicion"))));
        ok("/perfiles/la2/Posicion-LAS");
        // Dos Participantes sin Riot ID (Partidas viejas con "" en nombre y etiqueta).
        jdbc.update("""
                UPDATE perfil SET nombre_juego = '', etiqueta = ''
                 WHERE puuid IN ('la2-97300-j3', 'la2-97300-j4')""");
        ligaFalsa("[]");

        JsonNode detalle = ok("/partidas/LA2_97300").get("participantes");
        JsonNode rangos = ok("/partidas/LA2_97300/rangos");

        assertThat(StreamSupport.stream(detalle.spliterator(), false).map(p -> p.get("posicion").asInt()).sorted().toList())
                .containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9);
        assertThat(StreamSupport.stream(rangos.spliterator(), false).map(r -> r.get("posicion").asInt()).toList())
                .containsExactly(0, 1, 2, 3, 4, 5, 6, 7, 8, 9);
        assertThat(StreamSupport.stream(detalle.spliterator(), false).filter(p -> p.get("nombre").asString().isEmpty()))
                .hasSize(2);
        // Cada posición apunta al mismo Participante en los dos endpoints (el nivel de invocador es distinto por jugador).
        for (JsonNode p : detalle) {
            JsonNode r = rangos.get(p.get("posicion").asInt());
            assertThat(r.get("nivelInvocador")).isEqualTo(p.get("nivelInvocador"));
        }
    }

    @Test
    void siRiotRespondeConErrorLosRangosVienenNulosSinDar500() throws Exception {
        enRiot("Rango429", "puuid-rango429", partida("LA2_97100", 420, -1, false));
        ok("/perfiles/la2/Rango429-LAS");
        riot.stubFor(get(urlPathMatching("/lol/league/v4/entries/by-puuid/.*"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "0")));

        JsonNode rangos = ok("/partidas/LA2_97100/rangos");

        assertThat(rangos.size()).isEqualTo(10);
        for (JsonNode r : rangos) {
            assertThat(r.get("tier").isNull() && r.get("division").isNull() && r.get("lp").isNull()).isTrue();
            assertThat(r.has("nivelInvocador")).isTrue();      // lo guardado de la Partida igual sale
        }
        // Un 5xx tampoco da 500 (otra Partida, otros PUUID: no depende de la caché de errores).
        enRiot("Rango500", "puuid-rango500", partida("LA2_97200", 420, -1, false));
        ok("/perfiles/la2/Rango500-LAS");
        riot.stubFor(get(urlPathMatching("/lol/league/v4/entries/by-puuid/.*")).willReturn(aResponse().withStatus(503)));
        assertThat(ok("/partidas/LA2_97200/rangos").get(0).get("tier").isNull()).isTrue();
    }

    @Test
    void losRangosDeUnaPartidaInexistenteOMalFormadaDan404Y400SinLlamarARiot() throws Exception {
        assertThat(problema("/partidas/LA2_97999/rangos", 404).get("codigo").asString()).isEqualTo("PARTIDA_NO_ENCONTRADA");
        assertThat(problema("/partidas/la2_1/rangos", 400).get("codigo").asString()).isEqualTo("PARAMETRO_INVALIDO");
        assertThat(pedir("/partidas/LA2_1%00/rangos").statusCode()).isIn(400, 404);
        assertThat(llamadasALiga()).isZero();
    }

    @Test
    void unaPartidaViejaDevuelveDatosParcialesYUnaInexistenteOMalFormadaNoDa500() throws Exception {
        enRiot("Antigua", "puuid-antigua", partida("LA2_96100", 420, -1, false));    // JSON sin datos de KAN-45
        ok("/perfiles/la2/Antigua-LAS");

        JsonNode detalle = ok("/partidas/LA2_96100");

        assertThat(detalle.get("equipos").size()).isEqualTo(2);
        for (JsonNode e : detalle.get("equipos")) {
            assertThat(e.get("asesinatos").isInt()).isTrue();
            assertThat(e.get("torres").isNull() && e.get("barones").isNull() && e.get("dragones").isNull()).isTrue();
        }
        for (JsonNode p : detalle.get("participantes")) {
            assertThat(StreamSupport.stream(p.get("items").spliterator(), false)).hasSize(7).allMatch(JsonNode::isNull);
            assertThat(p.get("runaPrincipal").isNull() && p.get("nivelCampeon").isNull()).isTrue();
            assertThat(p.get("build").isNull()).isTrue();
            // KAN-79: Partidas sin esos datos (o anteriores a V19) → nulos, no 0.
            assertThat(p.get("danoRecibido").isNull() && p.get("centinelasColocadas").isNull()
                    && p.get("centinelasDestruidas").isNull() && p.get("centinelasControl").isNull()).isTrue();
            assertThat(p.get("puesto").isInt()).isTrue();                       // regresión: Nota y Puesto siguen
            assertThat(p.get("desglose").size()).isEqualTo(7);
        }
        assertThat(problema("/partidas/LA2_96199", 404).get("codigo").asString()).isEqualTo("PARTIDA_NO_ENCONTRADA");
        for (String malo : new String[] {"..%2F..%2Fetc", "LA2_1%00", "LA2_" + "9".repeat(40), "la2_1", "LA2_"}) {
            int estado = pedir("/partidas/" + malo).statusCode();
            assertThat(estado).as(malo).isIn(400, 404);
        }
    }

    @Test
    void conLosCamposNuevosLaNotaElPuestoYElDesgloseDelBuscadoNoCambian() throws Exception {
        enRiot("Regresion", "puuid-regresion", partida("LA2_96300", 420, -1, false));
        ok("/perfiles/la2/Regresion-LAS");
        JsonNode antes = ok("/partidas/LA2_96300");
        // Lo mismo, pero leyendo la Partida con el equipamiento cargado en la base (como si fuera nueva).
        jdbc.update("""
                UPDATE participante x SET hechizo1 = 4, hechizo2 = 14, runa_principal = 8005, nivel_campeon = 16
                  FROM partida p WHERE p.id = x.partida_id AND p.riot_id = 'LA2_96300'""");

        JsonNode despues = ok("/partidas/LA2_96300");

        for (int i = 0; i < 10; i++) {
            JsonNode a = antes.get("participantes").get(i);
            JsonNode d = despues.get("participantes").get(i);
            assertThat(d.get("nombre")).isEqualTo(a.get("nombre"));
            assertThat(d.get("nota")).isEqualTo(a.get("nota"));
            assertThat(d.get("puesto")).isEqualTo(a.get("puesto"));
            assertThat(d.get("estado")).isEqualTo(a.get("estado"));
            assertThat(d.get("desglose")).isEqualTo(a.get("desglose"));
            assertThat(d.get("nivelCampeon").asInt()).isEqualTo(16);
        }
        assertThat(despues.get("versionFormula")).isEqualTo(antes.get("versionFormula"));
    }

    @Test
    void elDetalleMarcaLosDuosConLaMismaReglaQueElHistorial() throws Exception {
        enRiot("DuoDetalle", "puuid-duo-detalle", partida("LA2_96200", 420, -1, false), partida("LA2_96201", 420, -1, false));
        for (String id : new String[] {"LA2_96200", "LA2_96201"}) {
            String prefijo = id.toLowerCase().replace('_', '-');
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(
                    PartidasDePruebaPublicas.jsonVariado(id, "puuid-duo-detalle", 420, -1)
                            .replace("\"gameStartTimestamp\":1767225600000",
                                    "\"gameStartTimestamp\":" + (id.endsWith("0") ? "1767225600000" : "1767000000000"))
                            .replace("\"puuid\":\"" + prefijo + "-j2\"", "\"puuid\":\"puuid-companero\""))));
        }
        ok("/perfiles/la2/DuoDetalle-LAS");

        JsonNode participantes = ok("/partidas/LA2_96200").get("participantes");

        List<String> duos = StreamSupport.stream(participantes.spliterator(), false)
                .filter(p -> p.get("duo").asBoolean()).map(p -> p.get("nombre").asString()).sorted().toList();
        assertThat(duos).containsExactly("DuoDetalle", "J2");
    }
}
