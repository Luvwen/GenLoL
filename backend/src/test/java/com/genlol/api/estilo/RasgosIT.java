package com.genlol.api.estilo;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.ingesta.ImportacionService;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Medias por personaje y Rol y clasificación de los rasgos de punta a punta (KAN-29). Cada test usa
 * sus propios ids de campeón: comparten la base.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RasgosIT {

    @LocalServerPort
    int port;

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void riotFalso(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
    }

    @Autowired
    ImportacionService importacion;

    @Autowired
    RasgosService rasgos;

    @MockitoSpyBean
    MediasRepositorio repositorio;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    /** Un Participante: m multiplica sus stats de estilo (1 = normal, 2 = el doble). */
    record J(String puuid, int campeon, String rol, double m, int muertes, int tiempo) {
        J(String puuid, int campeon, String rol) {
            this(puuid, campeon, rol, 1, 6, 1800);
        }
    }

    private static String json(J j, int equipo) {
        return """
                {"puuid":"%s","riotIdGameName":"N","riotIdTagline":"LAS","teamId":%d,"teamPosition":"%s",\
                "championId":%d,"win":%b,"gameEndedInEarlySurrender":%s,"timePlayed":%d,"kills":2,"deaths":%d,\
                "assists":3,"totalMinionsKilled":150,"neutralMinionsKilled":0,"goldEarned":9000,\
                "totalDamageDealtToChampions":12000,"visionScore":20,"damageDealtToObjectives":2000,"turretKills":0,\
                "dragonKills":0,"baronKills":0,"wardsPlaced":%d,"wardsKilled":%d,"detectorWardsPlaced":%d,\
                "challenges":{"laneMinionsFirst10Minutes":%d,"jungleCsBefore10Minutes":0,"takedownsFirstXMinutes":%d,\
                "killParticipation":%s,"killsNearEnemyTurret":%d}}""".formatted(j.puuid(), equipo, j.rol(), j.campeon(),
                equipo == 100, "%REMAKE%", j.tiempo(), j.muertes(), Math.round(20 * j.m()), Math.round(5 * j.m()),
                Math.round(4 * j.m()), Math.round(60 * j.m()), Math.round(2 * j.m()), 0.4 * j.m(), Math.round(2 * j.m()));
    }

    private static String partida(String id, int cola, boolean remake, List<J> jugadores) {
        StringBuilder p = new StringBuilder();
        for (int i = 0; i < jugadores.size(); i++) {
            p.append(i > 0 ? "," : "").append(json(jugadores.get(i), i < 5 ? 100 : 200));
        }
        return ("{\"metadata\":{\"matchId\":\"" + id + "\",\"participants\":[]},\"info\":{\"platformId\":\"LA2\","
                + "\"queueId\":" + cola + ",\"gameStartTimestamp\":1767225600000,\"gameDuration\":1800,"
                + "\"gameVersion\":\"16.1.1\",\"participants\":[" + p + "]}}").replace("%REMAKE%", Boolean.toString(remake));
    }

    /** Diez jugadores: los dados primero y el resto de relleno, con campeones que no se usan en los tests. */
    private static List<J> diez(String id, J... dados) {
        List<J> lista = new ArrayList<>(Arrays.asList(dados));
        String[] roles = {"TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY"};
        for (int i = lista.size(); i < 10; i++) {
            lista.add(new J(id.toLowerCase().replace('_', '-') + "-r" + i, 9000 + i, roles[i % 5]));
        }
        return lista;
    }

    /** Importa un Perfil con estas Partidas (de la más nueva a la más vieja). */
    private void importar(String nombre, String puuid, Map<String, String> partidas) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/LAS"))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20"))
                .willReturn(okJson(partidas.keySet().stream().map(k -> "\"" + k + "\"")
                        .collect(Collectors.joining(",", "[", "]")))));
        partidas.forEach((id, json) -> riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(json))));
        importacion.importarPrimeraVez(RiotId.parsear(nombre + "#LAS"), Plataforma.LA2);
    }

    private Long cantidad(int campeon, String rol, String rasgo) {
        return jdbc.queryForList("SELECT cantidad FROM rasgo_media WHERE campeon_id = ? AND rol_codigo = ? AND rasgo_codigo = ?",
                Long.class, campeon, rol, rasgo).stream().findFirst().orElse(0L);
    }

    @Test
    void elCatalogoDeRasgosCoincideConElCodigoYConLasColumnas() {
        assertThat(jdbc.queryForList("SELECT codigo FROM rasgo", String.class))
                .containsExactlyInAnyOrder(Arrays.stream(Rasgo.values()).map(Rasgo::name).toArray(String[]::new));
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                 WHERE table_schema = 'public' AND table_name = 'participante' AND column_name LIKE 'rasgo%'""",
                String.class)).containsExactlyInAnyOrder(Arrays.stream(Rasgo.values()).map(Rasgo::columna).toArray(String[]::new));
    }

    @Test
    void laMediaEsPorPersonajeYRolSinMezclar() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        partidas.put("LA2_91001", partida("LA2_91001", 420, false, diez("LA2_91001",
                new J("puuid-mezcla", 101, "TOP"), new J("m1-a", 101, "MIDDLE", 2, 6, 1800), new J("m1-b", 102, "TOP", 2, 6, 1800))));
        importar("Mezcla", "puuid-mezcla", partidas);

        assertThat(jdbc.queryForObject("SELECT suma FROM rasgo_media WHERE campeon_id = 101 AND rol_codigo = 'TOP' "
                + "AND rasgo_codigo = 'CS_10'", Double.class)).isEqualTo(60);
        assertThat(jdbc.queryForObject("SELECT suma FROM rasgo_media WHERE campeon_id = 101 AND rol_codigo = 'MIDDLE' "
                + "AND rasgo_codigo = 'CS_10'", Double.class)).isEqualTo(120);
        assertThat(jdbc.queryForObject("SELECT suma FROM rasgo_media WHERE campeon_id = 102 AND rol_codigo = 'TOP' "
                + "AND rasgo_codigo = 'CS_10'", Double.class)).isEqualTo(120);
        assertThat(cantidad(101, "TOP", "MUERTES")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rasgo_media WHERE campeon_id = 101 AND rol_codigo = 'TOP'",
                Integer.class)).isEqualTo(Rasgo.values().length);
    }

    @Test
    void laReferenciaIncluyeAlPropioJugadorYExcluyeRemakeAbandonoYColasNoEvaluables() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        partidas.put("LA2_92001", partida("LA2_92001", 420, false, diez("LA2_92001", new J("puuid-ref", 201, "TOP"))));
        partidas.put("LA2_92002", partida("LA2_92002", 420, true, diez("LA2_92002", new J("puuid-ref", 201, "TOP", 1, 6, 200))));
        partidas.put("LA2_92003", partida("LA2_92003", 450, false, diez("LA2_92003", new J("puuid-ref", 201, "TOP"))));
        partidas.put("LA2_92004", partida("LA2_92004", 440, false, diez("LA2_92004", new J("puuid-ref", 201, "TOP", 1, 6, 600))));
        importar("Referencia", "puuid-ref", partidas);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM partida WHERE riot_id LIKE 'LA2_9200%'", Integer.class)).isEqualTo(4);
        // Solo cuenta la primera: la segunda es Remake, la tercera ARAM y en la cuarta abandonó.
        assertThat(cantidad(201, "TOP", "CS_10")).isEqualTo(1);
    }

    @Test
    void laTablaDeMediasSeActualizaEnLaTransaccionQueGuardaLaPartida() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        partidas.put("LA2_93001", partida("LA2_93001", 420, false, diez("LA2_93001", new J("puuid-tx", 301, "TOP"))));
        importar("Transaccion", "puuid-tx", partidas);
        assertThat(cantidad(301, "TOP", "CS_10")).isEqualTo(1);
        long partidaId = jdbc.queryForObject("SELECT id FROM partida WHERE riot_id = 'LA2_93001'", Long.class);

        // Si la transacción de quien guarda se revierte, las medias tampoco cambian.
        tx.executeWithoutResult(estado -> {
            rasgos.acumular(partidaId);
            assertThat(cantidad(301, "TOP", "CS_10")).isEqualTo(2);
            estado.setRollbackOnly();
        });
        assertThat(cantidad(301, "TOP", "CS_10")).isEqualTo(1);
    }

    @Test
    void dePuntaAPuntaConMuestraDevuelveFortalezasYPuntosDebilesYSinMuestraNada() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 12; i++) {
            String id = "LA2_9400" + (10 + i);
            J yo = i == 0 ? new J("puuid-e2e", 401, "TOP", 2, 12, 1800) : new J("puuid-e2e", 401, "TOP");
            J otro = new J("e2e-otro-" + i, 401, "TOP");
            J raro = new J("e2e-raro-" + i, i == 0 ? 777 : 402, "JUNGLE");
            partidas.put(id, partida(id, 420, false, diez(id, yo, raro, new J("e2e-x-" + i, 403, "MIDDLE"),
                    new J("e2e-y-" + i, 404, "BOTTOM"), new J("e2e-z-" + i, 405, "UTILITY"), otro)));
        }
        importar("Puntas", "puuid-e2e", partidas);

        RasgosDeEstilo r = rasgos.de("LA2_940010", "puuid-e2e");

        // Media de 24 Participantes (él incluido): el doble en todo da ≈ +92 %; muere el doble, ≈ −92 %.
        assertThat(r.fortalezas()).hasSize(3).allSatisfy(f -> {
            assertThat(f.diferenciaPorcentual()).isCloseTo(92.0, within(0.1));
            assertThat(f.muestra()).isEqualTo(24);
        });
        assertThat(r.puntosDebiles()).singleElement().satisfies(d -> {
            assertThat(d.rasgo()).isEqualTo(Rasgo.MUERTES);
            assertThat(d.valor()).isCloseTo(12 / 30.0, within(1e-9));
            assertThat(d.media()).isCloseTo(6.25 / 30, within(1e-9));
        });
        // En una Partida en la que jugó normal, queda parejo: clasificado, sin rasgos destacados.
        assertThat(rasgos.de("LA2_940011", "puuid-e2e"))
                .isEqualTo(new RasgosDeEstilo(RasgosDeEstilo.Estado.CLASIFICADO, List.of(), List.of()));
        // Un personaje con una sola Partida en la base: sin muestra, sin rasgos.
        assertThat(rasgos.de("LA2_940010", "e2e-raro-0")).isEqualTo(RasgosDeEstilo.NINGUNO);
        // Ids inexistentes: vacío, sin error.
        assertThat(rasgos.de("LA2_1", "nadie")).isEqualTo(RasgosDeEstilo.NINGUNO);
    }

    @Test
    void porPartidaDaLoMismoQuePorParticipanteConDosConsultasFijas() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 11; i++) {
            String id = "LA2_9500" + (10 + i);
            J yo = i == 0 ? new J("puuid-lote", 501, "TOP", 2, 12, 1800) : new J("puuid-lote", 501, "TOP");
            partidas.put(id, partida(id, 420, false, diez(id, yo, new J("lote-otro-" + i, 501, "TOP"),
                    new J("lote-raro-" + i, i == 0 ? 778 : 502, "JUNGLE"))));
        }
        importar("Lote", "puuid-lote", partidas);
        long partidaId = jdbc.queryForObject("SELECT id FROM partida WHERE riot_id = 'LA2_950010'", Long.class);
        Map<String, Long> participante = new HashMap<>();
        jdbc.query("SELECT f.puuid, x.id FROM participante x JOIN perfil f ON f.id = x.perfil_id WHERE x.partida_id = ?",
                rs -> {
                    participante.put(rs.getString(1), rs.getLong(2));
                }, partidaId);
        clearInvocations(repositorio);

        Map<Long, RasgosDeEstilo> lote = rasgos.dePartida(partidaId);

        // Una consulta de valores y una de medias, ninguna por Participante.
        verify(repositorio, times(1)).participantesDePartida(partidaId);
        verify(repositorio, times(1)).mediasDePartida(partidaId);
        verify(repositorio, never()).medias(anyInt(), anyString());
        verify(repositorio, never()).participante(anyString(), anyString());
        assertThat(lote).hasSize(10);
        assertThat(lote.get(participante.get("puuid-lote")))
                .isEqualTo(rasgos.de("LA2_950010", "puuid-lote"))
                .satisfies(r -> assertThat(r.fortalezas()).hasSize(3));
        // Un personaje con una sola Partida en la base: sin muestra.
        assertThat(lote.get(participante.get("lote-raro-0"))).isEqualTo(RasgosDeEstilo.NINGUNO);
    }

    @Test
    void porPartidaSinClasificablesNoConsultaMedias() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        partidas.put("LA2_96001", partida("LA2_96001", 450, false, diez("LA2_96001", new J("puuid-aram", 601, "TOP"))));
        importar("AramLote", "puuid-aram", partidas);
        long partidaId = jdbc.queryForObject("SELECT id FROM partida WHERE riot_id = 'LA2_96001'", Long.class);
        clearInvocations(repositorio);

        assertThat(rasgos.dePartida(partidaId)).hasSize(10).allSatisfy((id, r) -> assertThat(r).isEqualTo(RasgosDeEstilo.NINGUNO));
        verify(repositorio, never()).mediasDePartida(anyLong());
        assertThat(rasgos.dePartida(Long.MAX_VALUE)).isEmpty();
    }

    private long perfil(String puuid) {
        return jdbc.queryForObject("SELECT id FROM perfil WHERE puuid = ?", Long.class, puuid);
    }

    /** Lleva las Partidas a la temporada en curso (las de prueba son de enero de 2026, antes de la vigente). */
    private void enLaTemporadaEnCurso(String... ids) {
        for (String id : ids) {
            assertThat(jdbc.update("UPDATE partida SET inicio = now() - interval '1 day' WHERE riot_id = ?", id)).isEqualTo(1);
        }
    }

    private JsonNode rasgosPorHttp(String nombre, int campeon) throws Exception {
        var respuesta = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/perfiles/la2/" + nombre + "-LAS/personajes/" + campeon + "/rasgos"))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(respuesta.statusCode()).as(respuesta.body()).isEqualTo(200);
        assertThat(respuesta.body()).doesNotContain("puuid").doesNotContain("perfilId");
        return JsonMapper.builder().build().readTree(respuesta.body());
    }

    @Test
    void porPersonajeTomaTodasLasDeSoloDuoYFlexDeLaTemporadaDeCualquierRol() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        partidas.put("LA2_97001", partida("LA2_97001", 420, false, diez("LA2_97001", new J("puuid-pj", 701, "MIDDLE"))));
        partidas.put("LA2_97002", partida("LA2_97002", 440, false, diez("LA2_97002", new J("puuid-pj", 701, "MIDDLE"))));
        partidas.put("LA2_97003", partida("LA2_97003", 420, false, diez("LA2_97003", new J("puuid-pj", 701, "TOP"))));
        partidas.put("LA2_97004", partida("LA2_97004", 420, false, diez("LA2_97004", new J("puuid-pj", 701, "TOP"))));
        // No cuentan: Normal Draft, Remake, ARAM, Abandono, otro personaje y una Partida de temporada anterior.
        partidas.put("LA2_97005", partida("LA2_97005", 400, false, diez("LA2_97005", new J("puuid-pj", 701, "TOP"))));
        partidas.put("LA2_97006", partida("LA2_97006", 420, true, diez("LA2_97006", new J("puuid-pj", 701, "TOP", 1, 6, 200))));
        partidas.put("LA2_97007", partida("LA2_97007", 450, false, diez("LA2_97007", new J("puuid-pj", 701, "TOP"))));
        partidas.put("LA2_97008", partida("LA2_97008", 440, false, diez("LA2_97008", new J("puuid-pj", 701, "TOP", 1, 6, 600))));
        partidas.put("LA2_97009", partida("LA2_97009", 420, false, diez("LA2_97009", new J("puuid-pj", 702, "TOP"))));
        partidas.put("LA2_97010", partida("LA2_97010", 420, false, diez("LA2_97010", new J("puuid-pj", 701, "TOP"))));
        importar("Personaje", "puuid-pj", enOrden(partidas));
        // LA2_97010 queda en enero de 2026: temporada anterior a la vigente.
        enLaTemporadaEnCurso("LA2_97001", "LA2_97002", "LA2_97003", "LA2_97004", "LA2_97005", "LA2_97006", "LA2_97007",
                "LA2_97008", "LA2_97009");
        long perfil = perfil("puuid-pj");

        List<MediasRepositorio.Participante> todas =
                repositorio.delPersonajeEnLaTemporada(perfil, 701, RasgosService.COLAS_DEL_PERSONAJE);
        assertThat(todas).extracting(MediasRepositorio.Participante::rol).containsExactlyInAnyOrder("MIDDLE", "MIDDLE", "TOP", "TOP");
        assertThat(repositorio.delPersonajeEnLaTemporada(perfil, 999, RasgosService.COLAS_DEL_PERSONAJE)).isEmpty();
    }

    @Test
    void porPersonajeConSoloNormalDraftOTemporadaAnteriorEsInsuficiente() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        partidas.put("LA2_97101", partida("LA2_97101", 400, false, diez("LA2_97101", new J("puuid-empate", 711, "JUNGLE"))));
        partidas.put("LA2_97102", partida("LA2_97102", 420, false, diez("LA2_97102", new J("puuid-empate", 711, "TOP"))));
        importar("Empate", "puuid-empate", enOrden(partidas));
        enLaTemporadaEnCurso("LA2_97101");

        assertThat(rasgos.dePersonaje(perfil("puuid-empate"), 711)).isEqualTo(RasgosDePersonaje.INSUFICIENTES);
    }

    @Test
    void porPersonajeDePuntaAPuntaConUnaSolaPartidaAlcanza() {
        var partidas = new java.util.LinkedHashMap<String, String>();
        var ids = new ArrayList<String>();
        for (int i = 0; i < 12; i++) {
            String id = "LA2_9720" + (10 + i);
            ids.add(id);
            // 5 Partidas con 721 (el doble en todo) y 7 con 722, cuya media se arma solo con esas 7.
            J yo = i < 5 ? new J("puuid-pj5", 721, "TOP", 2, 6, 1800) : new J("puuid-pj5", 722, "TOP");
            partidas.put(id, partida(id, 420, false, diez(id, yo, new J("pj5-otro-" + i, 721, "TOP"),
                    new J("pj5-otro2-" + i, 721, "TOP"))));
        }
        importar("Cinco", "puuid-pj5", enOrden(partidas));
        enLaTemporadaEnCurso(ids.toArray(String[]::new));

        RasgosDePersonaje r = rasgos.dePersonaje(perfil("puuid-pj5"), 721);

        assertThat(r.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(r.rol()).isEqualTo("TOP");
        assertThat(r.partidasUsadas()).isEqualTo(5);
        assertThat(r.fortalezas()).isNotEmpty().hasSizeLessThanOrEqualTo(3);
        // Con 722 la media tiene pocas Partidas (7) y se usa igual: parejo con ella.
        RasgosDePersonaje otro = rasgos.dePersonaje(perfil("puuid-pj5"), 722);
        assertThat(otro.estado()).isEqualTo(RasgosDePersonaje.Estado.OK);
        assertThat(otro.partidasUsadas()).isEqualTo(7);
        assertThat(otro.fortalezas()).isEmpty();
        assertThat(otro.puntosDebiles()).isEmpty();
    }

    @Test
    void porHttpUsaTodasLasPartidasDeLaTemporadaConValores() throws Exception {
        // 5 Partidas propias y 20 de otro Perfil donde también juega: 25 con el personaje 731 en TOP.
        // Farmea el doble que los otros 731 TOP de esas Partidas, que arman la media.
        var ids = new ArrayList<String>();
        var propias = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 5; i++) {
            String id = "LA2_97301" + i;
            ids.add(id);
            propias.put(id, partida(id, 420, false, diez(id, new J("puuid-mucho", 731, "TOP", 2, 6, 1800),
                    new J("mucho-otro-" + i, 731, "TOP"))));
        }
        importar("Mucho", "puuid-mucho", enOrden(propias));
        var ajenas = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 20; i++) {
            String id = "LA2_9732" + (10 + i);
            ids.add(id);
            ajenas.put(id, partida(id, 420, false, diez(id, new J("puuid-mucho-a", 732, "JUNGLE"),
                    new J("puuid-mucho", 731, "TOP", 2, 6, 1800), new J("mucho-otra-" + i, 731, "TOP"))));
        }
        importar("MuchoA", "puuid-mucho-a", enOrden(ajenas));
        enLaTemporadaEnCurso(ids.toArray(String[]::new));
        // Dos sin ningún valor (como las anteriores a V8): no cuentan.
        String sinValores = Arrays.stream(Rasgo.values()).map(r -> r.columna() + " = NULL").collect(Collectors.joining(", "));
        assertThat(jdbc.update("UPDATE participante SET " + sinValores
                + " WHERE perfil_id = ? AND partida_id IN (SELECT id FROM partida WHERE riot_id IN ('LA2_973010', 'LA2_973210'))",
                perfil("puuid-mucho"))).isEqualTo(2);

        JsonNode r = rasgosPorHttp("Mucho", 731);

        assertThat(r.get("estado").asString()).isEqualTo("OK");
        assertThat(r.get("campeonId").asInt()).isEqualTo(731);
        assertThat(r.get("rol").asString()).isEqualTo("TOP");
        assertThat(r.get("partidasUsadas").asInt()).isEqualTo(23);
        assertThat(r.get("fortalezas").size()).isBetween(1, 3);
        assertThat(r.get("puntosDebiles").isArray()).isTrue();
        for (JsonNode rasgo : r.get("fortalezas")) {
            assertThat(rasgo.get("rasgo").asString()).isIn(Arrays.stream(Rasgo.values()).map(Rasgo::name).toArray());
            assertThat(rasgo.get("valor").isNumber() && rasgo.get("media").isNumber()).isTrue();
            assertThat(rasgo.get("diferenciaPorcentual").asDouble()).isGreaterThanOrEqualTo(30.0);
            assertThat(rasgo.get("muestra").asLong()).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void porHttpConPartidasEnVariosRolesEsOkConRolNull() throws Exception {
        var partidas = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 5; i++) {
            String id = "LA2_9770" + i;
            String rol = i < 3 ? "TOP" : "JUNGLE";
            partidas.put(id, partida(id, i % 2 == 0 ? 420 : 440, false, diez(id, new J("puuid-mixto", 761, rol, 2, 6, 1800),
                    new J("mixto-otro-" + i, 761, rol))));
        }
        importar("Mixto", "puuid-mixto", enOrden(partidas));
        enLaTemporadaEnCurso(partidas.keySet().toArray(String[]::new));

        JsonNode r = rasgosPorHttp("Mixto", 761);

        assertThat(r.get("estado").asString()).isEqualTo("OK");
        assertThat(r.get("rol").isNull()).isTrue();
        assertThat(r.get("partidasUsadas").asInt()).isEqualTo(5);
    }

    /** Suma y cantidad por rasgo de un personaje y Rol, ordenadas: para comparar dos estados de la tabla. */
    private List<Map<String, Object>> medias(int campeon) {
        return jdbc.queryForList("""
                SELECT rol_codigo, rasgo_codigo, round(suma::numeric, 6) AS suma, cantidad
                  FROM rasgo_media WHERE campeon_id = ? ORDER BY rol_codigo, rasgo_codigo""", campeon);
    }

    @Test
    void elBackfillDeV9SumaUnaVezLoMismoQueLaAcumulacionYExcluyeLoNoClasificable() throws Exception {
        var partidas = new java.util.LinkedHashMap<String, String>();
        partidas.put("LA2_97401", partida("LA2_97401", 420, false, diez("LA2_97401", new J("puuid-bf", 741, "TOP"),
                new J("bf-a", 741, "TOP", 2, 3, 1800), new J("bf-b", 741, "MIDDLE"))));
        partidas.put("LA2_97402", partida("LA2_97402", 420, false, diez("LA2_97402", new J("puuid-bf", 741, "TOP", 3, 9, 1800))));
        // No cuentan: Remake, ARAM y Abandono (pocos minutos jugados).
        partidas.put("LA2_97403", partida("LA2_97403", 420, true, diez("LA2_97403", new J("puuid-bf", 741, "TOP"))));
        partidas.put("LA2_97404", partida("LA2_97404", 450, false, diez("LA2_97404", new J("puuid-bf", 741, "TOP"))));
        partidas.put("LA2_97405", partida("LA2_97405", 420, false, diez("LA2_97405", new J("puuid-bf", 741, "TOP", 1, 6, 200))));
        importar("Backfill", "puuid-bf", partidas);
        var acumuladas = medias(741);
        assertThat(acumuladas).isNotEmpty();
        assertThat(acumuladas).filteredOn(f -> f.get("rol_codigo").equals("TOP") && f.get("rasgo_codigo").equals("CS_10"))
                .singleElement().satisfies(f -> assertThat(((Number) f.get("cantidad")).longValue()).isEqualTo(3));

        // El INSERT del backfill tal como está en V9, sobre la tabla vacía, en una transacción que se descarta.
        String v9;
        try (var in = getClass().getResourceAsStream("/db/migration/V9__medias_rasgos.sql")) {
            v9 = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        int inicio = v9.lastIndexOf("INSERT INTO rasgo_media");
        String backfill = v9.substring(inicio, v9.indexOf(';', inicio)).replaceAll("\\s+", " ");
        // Usa las 7 columnas del enum: si se agrega un rasgo, este test obliga a revisar el backfill.
        for (Rasgo r : Rasgo.values()) {
            assertThat(backfill).contains("'" + r.name() + "', x." + r.columna());
        }
        var recalculadas = tx.execute(estado -> {
            estado.setRollbackOnly();
            // Tabla temporal vacía con la misma estructura: pg_temp va primero en el search_path, así el
            // INSERT de V9 tal cual escribe en ella. El rollback la descarta; la tabla real no se toca.
            jdbc.execute("CREATE TEMP TABLE rasgo_media (LIKE rasgo_media INCLUDING ALL)");
            jdbc.update(backfill);
            return medias(741);
        });

        assertThat(recalculadas).isEqualTo(acumuladas);
        assertThat(medias(741)).isEqualTo(acumuladas);   // fuera de la transacción se lee la tabla real, intacta
    }

    @Test
    void laListaBlancaDeIdsRechazaFormatosInvalidosYUnRolDesconocidoNoEntraEnLasMedias() {
        for (String[] ids : new String[][] {{"LA2_1'; DROP TABLE rasgo_media;--", "puuid"}, {"LA2_1", "x' OR '1'='1"},
                {"../LA2_1", "puuid"}, {null, "puuid"}, {"LA2_1", null}, {"la2_1", "puuid"}}) {
            assertThatIllegalArgumentException().isThrownBy(() -> rasgos.de(ids[0], ids[1]));
        }
        verify(repositorio, never()).participante(anyString(), anyString());

        // teamPosition fuera de la lista: la ingesta sigue, el Rol queda vacío y no suma a ninguna media.
        importar("RolRaro", "puuid-rol-raro", Map.of("LA2_97501",
                partida("LA2_97501", 420, false, diez("LA2_97501", new J("puuid-rol-raro", 742, "INVALID")))));
        assertThat(jdbc.queryForObject("""
                SELECT x.rol FROM participante x JOIN perfil f ON f.id = x.perfil_id WHERE f.puuid = 'puuid-rol-raro'""",
                String.class)).isNull();
        assertThat(medias(742)).isEmpty();
        assertThat(rasgos.de("LA2_97501", "puuid-rol-raro")).isEqualTo(RasgosDeEstilo.NINGUNO);
    }

    @Test
    void acumularEnParaleloSobreLasMismasMediasNoSeTrabaYSumaTodo() throws Exception {
        // Dos Partidas con los mismos 5 pares personaje y Rol: cada acumulación toca las mismas 35 filas.
        String[] roles = {"TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY"};
        long[] ids = new long[2];
        for (int k = 0; k < 2; k++) {
            String id = "LA2_9760" + k;
            List<J> jugadores = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                jugadores.add(new J("par-" + k + "-" + i, 751 + i % 5, roles[i % 5]));
            }
            importar("Paralelo" + k, "par-" + k + "-0", Map.of(id, partida(id, 420, false, jugadores)));
            ids[k] = jdbc.queryForObject("SELECT id FROM partida WHERE riot_id = ?", Long.class, id);
        }
        long antes = jdbc.queryForObject("SELECT sum(cantidad) FROM rasgo_media WHERE campeon_id BETWEEN 751 AND 755", Long.class);
        int porAcumulacion = tx.execute(estado -> {
            estado.setRollbackOnly();
            return repositorio.acumular(ids[0]);
        });

        int rondas = 15;
        var pool = Executors.newFixedThreadPool(2);
        try {
            for (int r = 0; r < rondas; r++) {
                var largada = new CountDownLatch(1);
                var tareas = new ArrayList<Future<Integer>>();
                for (long id : ids) {
                    tareas.add(pool.submit(() -> {
                        largada.await();
                        return tx.execute(estado -> repositorio.acumular(id));
                    }));
                }
                largada.countDown();
                for (var tarea : tareas) {
                    assertThat(tarea.get(30, TimeUnit.SECONDS)).isEqualTo(porAcumulacion);
                }
            }
        } finally {
            pool.shutdownNow();
        }

        long despues = jdbc.queryForObject("SELECT sum(cantidad) FROM rasgo_media WHERE campeon_id BETWEEN 751 AND 755", Long.class);
        // Cada fila suma 2 Participantes (uno por equipo) por acumulación.
        assertThat(despues - antes).isEqualTo(2L * rondas * 2 * porAcumulacion);
    }

    /** Inicios distintos según el orden del mapa: la primera es la más reciente (un día entre cada una). */
    private static Map<String, String> enOrden(Map<String, String> partidas) {
        var salida = new java.util.LinkedHashMap<String, String>();
        long inicio = 1767225600000L;
        for (var e : partidas.entrySet()) {
            salida.put(e.getKey(), e.getValue().replace("\"gameStartTimestamp\":1767225600000", "\"gameStartTimestamp\":" + inicio));
            inicio -= 86_400_000L;
        }
        return salida;
    }
}
