package com.genlol.api.riot;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;

import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** El cliente contra un servidor HTTP falso de Riot (WireMock): estados, reintentos y cabeceras. */
@ExtendWith(OutputCaptureExtension.class)
class RiotClientIT {

    private static final String CLAVE = "RGAPI-clave-de-prueba-secreta";

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private final RelojFalso reloj = new RelojFalso();

    private RiotClient cliente() {
        return cliente(1.0);
    }

    private RiotClient cliente(double azar) {
        var props = new RiotClienteProperties(riot.baseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2), 3,
                Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130),
                List.of(new RiotClienteProperties.Limite(20, Duration.ofSeconds(1))), 5, Duration.ofSeconds(30));
        return new RiotClient(CLAVE, props, reloj, reloj, () -> azar);
    }

    @Test
    void resuelveUnPuuidAUnaCuentaConLaClaveEnLaCabecera() {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-puuid/abc-123"))
                .willReturn(okJson("""
                        {"puuid":"abc-123","gameName":"Hide on bush","tagLine":"KR1","campoNuevo":true}""")));

        CuentaRiot cuenta = cliente().cuentaPorPuuidSiHayCupo("abc-123", Plataforma.KR).orElseThrow();

        assertThat(cuenta.gameName()).isEqualTo("Hide on bush");
        assertThat(cuenta.tagLine()).isEqualTo("KR1");
        assertThat(cuenta.puuid()).isEqualTo("abc-123");
        riot.verify(1, getRequestedFor(urlPathEqualTo("/riot/account/v1/accounts/by-puuid/abc-123"))
                .withHeader("X-Riot-Token", equalTo(CLAVE)));
    }

    @Test
    void unPuuidInexistenteEsNoEncontradoYUnPuuidInvalidoNiSale() {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-puuid/no-existe")).willReturn(aResponse().withStatus(404)));

        assertThatThrownBy(() -> cliente().cuentaPorPuuidSiHayCupo("no-existe", Plataforma.KR))
                .isInstanceOf(RiotException.NoEncontrado.class);
        assertThatThrownBy(() -> cliente().cuentaPorPuuidSiHayCupo("../x", Plataforma.KR))
                .isInstanceOf(IllegalArgumentException.class);
        riot.verify(1, getRequestedFor(urlPathEqualTo("/riot/account/v1/accounts/by-puuid/no-existe")));
    }

    @Test
    void resuelveUnRiotIdAPuuidConLaClaveEnLaCabecera() {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Hide%20on%20bush/KR1"))
                .willReturn(okJson("""
                        {"puuid":"abc-123","gameName":"Hide on bush","tagLine":"KR1","campoNuevo":true}""")));

        CuentaRiot cuenta = cliente().cuentaPorRiotId(RiotId.parsear("Hide on bush#KR1"), Plataforma.KR);

        assertThat(cuenta.puuid()).isEqualTo("abc-123");
        riot.verify(getRequestedFor(urlPathEqualTo("/riot/account/v1/accounts/by-riot-id/Hide%20on%20bush/KR1"))
                .withHeader("X-Riot-Token", equalTo(CLAVE)));
        assertThat(riot.getAllServeEvents()).allSatisfy(e -> assertThat(e.getRequest().getUrl()).doesNotContain(CLAVE));
    }

    @Test
    void codificaLosCaracteresDelNombre() {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Jos%C3%A9%20P./LAN"))
                .willReturn(okJson("{\"puuid\":\"p\",\"gameName\":\"José P.\",\"tagLine\":\"LAN\"}")));

        assertThat(cliente().cuentaPorRiotId(RiotId.parsear("José P.#LAN"), Plataforma.LA1).puuid()).isEqualTo("p");
    }

    @Test
    void un404EsNoEncontradoSinReintentar() {
        riot.stubFor(get(urlPathEqualTo("/riot/account/v1/accounts/by-riot-id/Nadie/XYZ"))
                .willReturn(aResponse().withStatus(404).withBody("{\"status\":{\"message\":\"Data not found\"}}")));

        assertThatThrownBy(() -> cliente().cuentaPorRiotId(RiotId.parsear("Nadie#XYZ"), Plataforma.LA2))
                .isInstanceOf(RiotException.NoEncontrado.class)
                .hasMessageNotContaining("Data not found");
        riot.verify(1, getRequestedFor(urlPathEqualTo("/riot/account/v1/accounts/by-riot-id/Nadie/XYZ")));
        assertThat(reloj.esperas).isEmpty();
    }

    @Test
    void traeLaListaDeIdsYElDetalleDeUnaPartida() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/abc-123/ids?start=0&count=20"))
                .willReturn(okJson("[\"LA2_111\",\"LA2_110\"]")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_111")).willReturn(okJson("""
                {"metadata":{"matchId":"LA2_111","participants":["abc-123"]},
                 "info":{"platformId":"LA2","queueId":420,"gameStartTimestamp":1767225600000,"gameDuration":1830,
                         "gameVersion":"16.1.1","desconocido":1,
                         "participants":[{"puuid":"abc-123","riotIdGameName":"Uno","riotIdTagline":"LAS","teamId":100,
                           "teamPosition":"JUNGLE","championId":64,"win":true,"gameEndedInEarlySurrender":false,
                           "timePlayed":1830,"kills":7,"deaths":2,"assists":11,"totalMinionsKilled":40,
                           "neutralMinionsKilled":150,"goldEarned":12500,"totalDamageDealtToChampions":18000,
                           "visionScore":35,"damageDealtToObjectives":22000,"turretKills":1,"dragonKills":3,
                           "baronKills":1}]}}""")));

        RiotClient cliente = cliente();
        List<String> ids = cliente.idsDePartidas("abc-123", Plataforma.LA2, 0, 20);
        PartidaRiot partida = cliente.partida(ids.getFirst(), Plataforma.LA2);

        assertThat(ids).containsExactly("LA2_111", "LA2_110");
        assertThat(partida.info().queueId()).isEqualTo(420);
        assertThat(partida.info().participants()).singleElement().satisfies(p -> {
            assertThat(p.teamPosition()).isEqualTo("JUNGLE");
            assertThat(p.kills()).isEqualTo(7);
            assertThat(p.neutralMinionsKilled()).isEqualTo(150);
        });
    }

    @Test
    void un429EsperaRetryAfterYReintenta() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_5")).inScenario("429")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "7"))
                .willSetStateTo("libre"));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_5")).inScenario("429")
                .whenScenarioStateIs("libre")
                .willReturn(okJson("{\"metadata\":{\"matchId\":\"LA2_5\",\"participants\":[]},\"info\":null}")));

        PartidaRiot partida = cliente().partida("LA2_5", Plataforma.LA2);

        assertThat(partida.metadata().matchId()).isEqualTo("LA2_5");
        assertThat(reloj.esperas).containsExactly(Duration.ofSeconds(7));
    }

    @Test
    void traeLaCronologiaDeUnaPartidaSoloConLoQueSeUsa() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_69/timeline")).willReturn(okJson("""
                {"metadata":{"dataVersion":"2","matchId":"LA2_69","participants":["abc-123"]},
                 "info":{"frameInterval":60000,"gameId":69,"participants":[{"participantId":1,"puuid":"abc-123"}],
                         "frames":[{"timestamp":0,"participantFrames":{"1":{"totalGold":500}},"events":[
                           {"type":"CHAMPION_KILL","timestamp":1,"killerId":1,"position":{"x":1,"y":2}},
                           {"type":"ITEM_PURCHASED","timestamp":5400,"participantId":1,"itemId":1055}]}]}}""")));

        CronologiaRiot c = cliente().cronologia("LA2_69", Plataforma.LA2);

        assertThat(c.metadata().matchId()).isEqualTo("LA2_69");
        assertThat(c.info().participants()).singleElement().satisfies(p -> assertThat(p.puuid()).isEqualTo("abc-123"));
        assertThat(c.info().frames().getFirst().events()).hasSize(2).last()
                .satisfies(e -> assertThat(e.itemId().intValue()).isEqualTo(1055));
        assertThatThrownBy(() -> cliente().cronologia("../otra", Plataforma.LA2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cliente().cronologia("LA2_70", Plataforma.LA2)).isInstanceOf(RiotException.NoEncontrado.class);
    }

    @Test
    void laCronologiaDeBajaPrioridadNoEsperaNiReintentaYSinCupoNoLlama() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_69/timeline")).willReturn(okJson("""
                {"metadata":{"matchId":"LA2_69"},"info":{"participants":[],"frames":[]}}""")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_71/timeline")).willReturn(aResponse().withStatus(503)));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_72/timeline"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "2")));
        RiotClient cliente = cliente();

        assertThat(cliente.cronologiaSiHayCupo("LA2_69", Plataforma.LA2).orElseThrow().metadata().matchId())
                .isEqualTo("LA2_69");
        assertThatThrownBy(() -> cliente.cronologiaSiHayCupo("LA2_70", Plataforma.LA2))
                .isInstanceOf(RiotException.NoEncontrado.class);
        assertThatThrownBy(() -> cliente.cronologiaSiHayCupo("../otra", Plataforma.LA2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cliente.cronologiaSiHayCupo("LA2_71", Plataforma.LA2))
                .isInstanceOfSatisfying(RiotException.NoDisponible.class, e -> assertThat(e.frenado()).isFalse());
        assertThatThrownBy(() -> cliente.cronologiaSiHayCupo("LA2_72", Plataforma.LA2))
                .isInstanceOfSatisfying(RiotException.NoDisponible.class, e -> assertThat(e.frenado()).isTrue());
        riot.verify(1, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_71/timeline")));
        riot.verify(1, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_72/timeline")));
        // El 429 frenó al cluster: ya no hay cupo y no se llama.
        assertThat(cliente.cronologiaSiHayCupo("LA2_69", Plataforma.LA2)).isEmpty();
        riot.verify(1, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_69/timeline")));
        assertThat(reloj.esperas).isEmpty();
    }

    @Test
    void unaRespuestaQuePasaElTopeOQueNoSeEntiendeEsInvalidaSinReintentar() {
        String enorme = "{\"metadata\":{\"matchId\":\"LA2_71\"},\"relleno\":\"" + "x".repeat((int) RiotClient.MAXIMO_BYTES) + "\"}";
        String grande = "{\"metadata\":{\"matchId\":\"LA2_72\"},\"relleno\":\"" + "x".repeat((int) RiotClient.MAXIMO_BYTES - 100) + "\"}";
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_71/timeline")).willReturn(okJson(enorme)));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_72/timeline")).willReturn(okJson(grande)));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_73/timeline")).willReturn(okJson("{\"info\":{\"frames\":{}}}")));

        for (String id : List.of("LA2_71", "LA2_73")) {
            assertThatThrownBy(() -> cliente().cronologia(id, Plataforma.LA2))
                    .isInstanceOf(RiotException.RespuestaInvalida.class);
            riot.verify(1, getRequestedFor(urlEqualTo("/lol/match/v5/matches/" + id + "/timeline")));
        }
        assertThat(cliente().cronologia("LA2_72", Plataforma.LA2).metadata().matchId()).isEqualTo("LA2_72");
    }

    @Test
    void siLaConexionSeCortaMientrasLlegaElCuerpoSeReintenta() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_74/timeline"))
                .willReturn(aResponse().withStatus(200).withFault(Fault.MALFORMED_RESPONSE_CHUNK)));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_75/timeline"))
                .willReturn(okJson("{\"metadata\":{\"matchId\":\"LA2_75\"}}").withChunkedDribbleDelay(5, 6000)));

        for (String id : List.of("LA2_74", "LA2_75")) {
            assertThatThrownBy(() -> cliente().cronologia(id, Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class)
                    .isNotInstanceOf(RiotException.RespuestaInvalida.class);
            riot.verify(4, getRequestedFor(urlEqualTo("/lol/match/v5/matches/" + id + "/timeline")));
        }
    }

    @Test
    void unRetryAfterDemasiadoLargoBloqueaLosPedidosSiguientes() {
        riot.stubFor(get(urlPathMatching("/lol/match/v5/matches/LA2_7[67]"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "600")));
        RiotClient cliente = cliente();

        for (String id : List.of("LA2_76", "LA2_77", "LA2_76")) {
            assertThatThrownBy(() -> cliente.partida(id, Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        }

        riot.verify(1, getRequestedFor(urlPathMatching("/lol/match/v5/matches/LA2_7[67]")));
    }

    @Test
    void un5xxReintentaTresVecesConBackoffYDespuesFalla(CapturedOutput salida) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_9")).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> cliente().partida("LA2_9", Plataforma.LA2))
                .isInstanceOf(RiotException.NoDisponible.class);

        riot.verify(4, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_9")));
        assertThat(reloj.esperas).containsExactly(Duration.ofMillis(500), Duration.ofMillis(1000), Duration.ofMillis(2000));
        assertThat(salida.getAll()).contains("reintento 3 de 3").doesNotContain(CLAVE);
    }

    @Test
    void un401O403EsClaveInvalidaSinReintentar(CapturedOutput salida) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_1")).willReturn(aResponse().withStatus(401)));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_2")).willReturn(aResponse().withStatus(403)));

        // Un cliente por caso: la clave rechazada abre el circuito (ver unaClaveRechazadaAbreElCircuito).
        assertThatThrownBy(() -> cliente().partida("LA2_1", Plataforma.LA2)).isInstanceOf(RiotException.ClaveInvalida.class);
        assertThatThrownBy(() -> cliente().partida("LA2_2", Plataforma.LA2))
                .isInstanceOf(RiotException.ClaveInvalida.class).hasMessageNotContaining(CLAVE);
        riot.verify(1, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_1")));
        assertThat(salida.getAll()).doesNotContain(CLAVE);
    }

    @Test
    void un429PersistenteAgotaLosReintentos() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_7"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "2")));

        assertThatThrownBy(() -> cliente().partida("LA2_7", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);

        riot.verify(4, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_7")));
        assertThat(reloj.esperas).containsExactly(Duration.ofSeconds(2), Duration.ofSeconds(2), Duration.ofSeconds(2));
    }

    @Test
    void unRetryAfterMayorQueLaEsperaMaximaFallaSinReintentarAntes() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_6"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "3600")));

        assertThatThrownBy(() -> cliente().partida("LA2_6", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);

        riot.verify(1, getRequestedFor(urlEqualTo("/lol/match/v5/matches/LA2_6")));
        assertThat(reloj.esperas).isEmpty();
    }

    @Test
    void unCuerpoIlegibleEsUnErrorGenericoSinElContenido() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_8")).willReturn(okJson("{secreto-roto")));

        assertThatThrownBy(() -> cliente().partida("LA2_8", Plataforma.LA2))
                .isInstanceOf(RiotException.NoDisponible.class).hasMessageNotContaining("secreto");
    }

    @Test
    void elCircuitoSeAbreTrasCincoFallasYCortaSinLlamar() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_3")).willReturn(aResponse().withStatus(500)));
        RiotClient cliente = cliente();
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> cliente.partida("LA2_3", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        }
        riot.resetRequests();

        assertThatThrownBy(() -> cliente.partida("LA2_3", Plataforma.LA2))
                .isInstanceOf(RiotException.NoDisponible.class).hasMessageContaining("demasiadas fallas");
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    @Test
    void unaClaveRechazadaAbreElCircuito() {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_4")).willReturn(aResponse().withStatus(403)));
        RiotClient cliente = cliente();
        assertThatThrownBy(() -> cliente.partida("LA2_4", Plataforma.LA2)).isInstanceOf(RiotException.ClaveInvalida.class);
        riot.resetRequests();

        assertThatThrownBy(() -> cliente.partida("LA2_4", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    @Test
    void rechazaIdsQueNoSonDeRiotSinLlamar() {
        RiotClient cliente = cliente();

        assertThatThrownBy(() -> cliente.partida("../../admin", Plataforma.LA2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cliente.idsDePartidas("a/b", Plataforma.LA2, 0, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cliente.idsDePartidas("abc", Plataforma.LA2, 0, 101)).isInstanceOf(IllegalArgumentException.class);
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    // League-v4 (KAN-39): rango del Perfil buscado, al host de la plataforma.

    @Test
    void traeElRangoPorColaIgnorandoCamposNuevos() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(okJson("""
                [{"leagueId":"x","queueType":"RANKED_SOLO_5x5","tier":"GOLD","rank":"II","leaguePoints":45,
                  "wins":30,"losses":25,"hotStreak":false,"campoNuevo":1},
                 {"queueType":"RANKED_FLEX_SR","tier":"MASTER","rank":"I","leaguePoints":120,"wins":10,"losses":4}]""")));

        List<RangoRiot> rangos = cliente().rangos("abc-123", Plataforma.LA2);

        assertThat(rangos).containsExactly(new RangoRiot("RANKED_SOLO_5x5", "GOLD", "II", 45, 30, 25),
                new RangoRiot("RANKED_FLEX_SR", "MASTER", "I", 120, 10, 4));
        riot.verify(getRequestedFor(urlPathEqualTo("/lol/league/v4/entries/by-puuid/abc-123"))
                .withHeader("X-Riot-Token", equalTo(CLAVE)));
    }

    // Summoner-v4 (KAN-56): ícono y nivel, al host de la plataforma.

    @Test
    void traeIconoYNivelDelInvocadorIgnorandoCamposNuevos() {
        riot.stubFor(get(urlEqualTo("/lol/summoner/v4/summoners/by-puuid/abc-123")).willReturn(okJson("""
                {"puuid":"abc-123","profileIconId":4568,"revisionDate":1767225600000,"summonerLevel":312,"campoNuevo":1}""")));

        assertThat(cliente().invocador("abc-123", Plataforma.LA2)).isEqualTo(new InvocadorRiot(4568L, 312L));
        riot.verify(getRequestedFor(urlPathEqualTo("/lol/summoner/v4/summoners/by-puuid/abc-123"))
                .withHeader("X-Riot-Token", equalTo(CLAVE)));
    }

    @Test
    void unInvocadorSinIconoDevuelveElCampoNulo() {
        riot.stubFor(get(urlEqualTo("/lol/summoner/v4/summoners/by-puuid/abc-123")).willReturn(okJson("{\"summonerLevel\":31}")));

        assertThat(cliente().invocador("abc-123", Plataforma.LA2)).isEqualTo(new InvocadorRiot(null, 31L));
    }

    @Test
    void sinColasClasificatoriasDevuelveUnaListaVacia() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(okJson("[]")));

        assertThat(cliente().rangos("abc-123", Plataforma.LA2)).isEmpty();
    }

    @Test
    void elRangoUsaElHostDeLaPlataformaYSuPropioLimite() {
        var props = new RiotClienteProperties(riot.baseUrl() + "/{host}", Duration.ofSeconds(2), Duration.ofSeconds(2), 3,
                Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130),
                List.of(new RiotClienteProperties.Limite(20, Duration.ofSeconds(1))), 5, Duration.ofSeconds(30));
        riot.stubFor(get(urlEqualTo("/la2/lol/league/v4/entries/by-puuid/abc-123")).willReturn(okJson("[]")));

        new RiotClient(CLAVE, props, reloj, reloj, () -> 1.0).rangos("abc-123", Plataforma.LA2);

        riot.verify(1, getRequestedFor(urlPathEqualTo("/la2/lol/league/v4/entries/by-puuid/abc-123")));
    }

    @Test
    void elRangoReintentaUn429RespetandoRetryAfter() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).inScenario("429-rango")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "3"))
                .willSetStateTo("libre"));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).inScenario("429-rango")
                .whenScenarioStateIs("libre").willReturn(okJson("[]")));

        assertThat(cliente().rangos("abc-123", Plataforma.LA2)).isEmpty();
        assertThat(reloj.esperas).containsExactly(Duration.ofSeconds(3));
    }

    @Test
    void elRangoConUn5xxPersistenteFallaTrasLosReintentos() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> cliente().rangos("abc-123", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        riot.verify(4, getRequestedFor(urlPathEqualTo("/lol/league/v4/entries/by-puuid/abc-123")));
    }

    @Test
    void elRangoRechazaUnPuuidInvalidoSinLlamar() {
        assertThatThrownBy(() -> cliente().rangos("a/b", Plataforma.LA2)).isInstanceOf(IllegalArgumentException.class);
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    @Test
    void cincoFallasDelRangoAbrenElCircuitoYLaSiguienteNoLlamaARiot() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(aResponse().withStatus(500)));
        RiotClient cliente = cliente();
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> cliente.rangos("abc-123", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        }
        riot.resetRequests();

        assertThatThrownBy(() -> cliente.rangos("abc-123", Plataforma.LA2))
                .isInstanceOf(RiotException.NoDisponible.class).hasMessageContaining("demasiadas fallas");
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    // League-v4 de baja prioridad (KAN-79): sin espera ni reintentos.

    @Test
    void rangosSiHayCupoTraeElRangoConUnaSolaLlamada() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(okJson("""
                [{"queueType":"RANKED_SOLO_5x5","tier":"GOLD","rank":"II","leaguePoints":45,"wins":30,"losses":25}]""")));

        assertThat(cliente().rangosSiHayCupo("abc-123", Plataforma.LA2)).contains(
                List.of(new RangoRiot("RANKED_SOLO_5x5", "GOLD", "II", 45, 30, 25)));
        riot.verify(1, getRequestedFor(urlPathEqualTo("/lol/league/v4/entries/by-puuid/abc-123")));
    }

    @Test
    void rangosSiHayCupoSinCupoInmediatoDevuelveVacioSinLlamarNiEsperar() {
        riot.stubFor(get(urlPathMatching("/lol/league/v4/entries/by-puuid/.*")).willReturn(okJson("[]")));
        RiotClient cliente = cliente();
        int atendidas = 0;
        for (int i = 0; i < 30; i++) {
            if (cliente.rangosSiHayCupo("abc-123", Plataforma.LA2).isPresent()) {
                atendidas++;
            }
        }

        assertThat(atendidas).isEqualTo(14);        // 20 por segundo menos el 30 % reservado a las búsquedas
        riot.verify(14, getRequestedFor(urlPathMatching("/lol/league/v4/entries/by-puuid/.*")));
        assertThat(reloj.esperas).isEmpty();
    }

    @Test
    void rangosSiHayCupoNoReintientaUn429NiUn5xx() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/limite"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "2")));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/caido")).willReturn(aResponse().withStatus(503)));
        RiotClient cliente = cliente();

        assertThatThrownBy(() -> cliente.rangosSiHayCupo("caido", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        riot.verify(1, getRequestedFor(urlPathEqualTo("/lol/league/v4/entries/by-puuid/caido")));
        assertThatThrownBy(() -> cliente.rangosSiHayCupo("limite", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        riot.verify(1, getRequestedFor(urlPathEqualTo("/lol/league/v4/entries/by-puuid/limite")));
        assertThat(reloj.esperas).isEmpty();
        // El 429 frenó al host por su Retry-After: ahora no hay cupo.
        assertThat(cliente.rangosSiHayCupo("abc-123", Plataforma.LA2)).isEmpty();
    }

    @Test
    void rangosSiHayCupoConElCircuitoAbiertoPorLasBusquedasFallaSinLlamar() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(aResponse().withStatus(500)));
        RiotClient cliente = cliente();
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> cliente.rangos("abc-123", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        }
        riot.resetRequests();

        assertThatThrownBy(() -> cliente.rangosSiHayCupo("abc-123", Plataforma.LA2))
                .isInstanceOf(RiotException.NoDisponible.class).hasMessageContaining("demasiadas fallas");
        assertThat(riot.getAllServeEvents()).isEmpty();
    }

    @Test
    void losErroresDeTercerosNoAbrenElCircuitoDeLasBusquedas() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/tercero")).willReturn(aResponse().withStatus(500)));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/buscado")).willReturn(okJson("[]")));
        RiotClient cliente = cliente();
        for (int i = 0; i < 10; i++) {       // el doble de las fallas que abren el circuito
            assertThatThrownBy(() -> cliente.rangosSiHayCupo("tercero", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        }

        assertThat(cliente.rangos("buscado", Plataforma.LA2)).isEmpty();     // la búsqueda sigue pasando
        riot.verify(10, getRequestedFor(urlPathEqualTo("/lol/league/v4/entries/by-puuid/tercero")));
    }

    @Test
    void conElCircuitoSemiabiertoLosTercerosNoTomanLaLlamadaDePrueba() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(aResponse().withStatus(500)));
        RiotClient cliente = cliente();
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> cliente.rangos("abc-123", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        }
        reloj.avanzar(Duration.ofSeconds(31));      // venció: el circuito queda semiabierto con la primera llamada real
        riot.resetRequests();

        assertThatThrownBy(() -> cliente.rangosSiHayCupo("abc-123", Plataforma.LA2)).isInstanceOf(RiotException.NoDisponible.class);
        assertThat(riot.getAllServeEvents()).isEmpty();
        // La llamada de prueba sigue disponible para las búsquedas.
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/abc-123")).willReturn(okJson("[]")));
        assertThat(cliente.rangos("abc-123", Plataforma.LA2)).isEmpty();
    }

    // League-v4 Apex de baja prioridad (KAN-89).

    @Test
    void ligaApexSiHayCupoVaALaRutaDeLaColaYElTierConLaClaveEnLaCabecera() {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/masterleagues/by-queue/RANKED_FLEX_SR")).willReturn(okJson("""
                {"tier":"MASTER","queue":"RANKED_FLEX_SR","name":"viejo","entries":[
                 {"puuid":"p-1","leaguePoints":120,"rank":"I","wins":10,"losses":8,"veteran":true,"inactive":false,
                  "freshBlood":false,"hotStreak":true,"campoNuevo":1}]}""")));

        LigaApexRiot liga = cliente().ligaApexSiHayCupo(Plataforma.NA1, ColaApex.FLEX, TierApex.MASTER).orElseThrow();

        assertThat(liga.tier()).isEqualTo("MASTER");
        assertThat(liga.entries()).containsExactly(
                new EntradaApexRiot("p-1", 120, "I", 10, 8, true, false, false, true));
        riot.verify(1, getRequestedFor(urlPathEqualTo("/lol/league/v4/masterleagues/by-queue/RANKED_FLEX_SR"))
                .withHeader("X-Riot-Token", equalTo(CLAVE)));
        assertThat(riot.getAllServeEvents()).allSatisfy(e -> assertThat(e.getRequest().getUrl()).doesNotContain(CLAVE));
    }

    @Test
    void ligaApexSiHayCupoSinCupoInmediatoDevuelveVacioSinLlamarNiEsperar() {
        riot.stubFor(get(urlPathMatching("/lol/league/v4/challengerleagues/by-queue/.*"))
                .willReturn(okJson("{\"tier\":\"CHALLENGER\",\"queue\":\"RANKED_SOLO_5x5\",\"entries\":[]}")));
        RiotClient cliente = cliente();
        int atendidas = 0;
        for (int i = 0; i < 30; i++) {
            if (cliente.ligaApexSiHayCupo(Plataforma.LA2, ColaApex.SOLO, TierApex.CHALLENGER).isPresent()) {
                atendidas++;
            }
        }

        assertThat(atendidas).isEqualTo(14);        // 20 por segundo menos el 30 % reservado a las búsquedas
        riot.verify(14, getRequestedFor(urlPathMatching("/lol/league/v4/challengerleagues/by-queue/.*")));
        assertThat(reloj.esperas).isEmpty();
    }
}
