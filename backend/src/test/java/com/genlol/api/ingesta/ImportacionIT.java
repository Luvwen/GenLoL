package com.genlol.api.ingesta;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Importación inicial de punta a punta: Riot falso (WireMock) + Postgres real (Testcontainers). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ImportacionIT {

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @DynamicPropertySource
    static void riotFalso(DynamicPropertyRegistry registro) {
        registro.add("genlol.riot.cliente.url-base", riot::baseUrl);
        registro.add("genlol.riot.cliente.backoff-inicial", () -> "1ms");
        registro.add("genlol.riot.cliente.backoff-maximo", () -> "5ms");
        // Una lista se reemplaza entera: hay que dar cada elemento completo.
        registro.add("genlol.riot.cliente.limites[0].solicitudes", () -> "1000");
        registro.add("genlol.riot.cliente.limites[0].ventana", () -> "1s");
        registro.add("genlol.riot.cliente.fallas-para-abrir-circuito", () -> "1000");
    }

    @Autowired
    ImportacionService importacion;

    @Autowired
    JdbcTemplate jdbc;

    // --- helpers -----------------------------------------------------------

    private void cuenta(String nombre, String tag, String puuid) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/" + nombre + "/" + tag))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"" + tag + "\"}")));
    }

    private List<String> partidas(String puuid, String prefijo, int cantidad) {
        // Ancho fijo (prefijo de 2 dígitos + índice de 3) para que los ids de distintos tests no choquen.
        List<String> ids = IntStream.range(0, cantidad)
                .mapToObj(i -> String.format("LA2_%02d%03d", Integer.parseInt(prefijo), i)).toList();
        String lista = ids.stream().map(id -> "\"" + id + "\"").reduce((a, b) -> a + "," + b).map(s -> "[" + s + "]").orElse("[]");
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/" + puuid + "/ids?start=0&count=20")).willReturn(okJson(lista)));
        for (String id : ids) {
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(PartidasDePrueba.json(id, puuid, 420, 10))));
        }
        return ids;
    }

    private int partidasDe(String puuid) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM participante x JOIN perfil p ON p.id = x.perfil_id WHERE p.puuid = ?""", Integer.class, puuid);
    }

    private int perfilesCon(String puuid) {
        return jdbc.queryForObject("SELECT count(*) FROM perfil WHERE puuid = ?", Integer.class, puuid);
    }

    private List<String> partidasCompartidas(String puuid, String prefijo, int cantidad, String otros) {
        List<String> ids = partidas(puuid, prefijo, cantidad);
        for (String id : ids) {
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id))
                    .willReturn(okJson(PartidasDePrueba.json(id, puuid, 420, 10, otros))));
        }
        return ids;
    }

    private void demorar(String id, String puuid) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id))
                .willReturn(okJson(PartidasDePrueba.json(id, puuid, 420, 10)).withFixedDelay(400)));
    }

    private void demorar(String id, String puuid, String otros) {
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id))
                .willReturn(okJson(PartidasDePrueba.json(id, puuid, 420, 10, otros)).withFixedDelay(400)));
    }

    // --- tests -------------------------------------------------------------

    @Test
    void laPrimeraBusquedaGuardaLasVeintePartidasYLaActualizacion() {
        cuenta("Uno", "LAS", "puuid-uno");
        List<String> ids = partidas("puuid-uno", "1", 20);

        var resultado = importacion.importarPrimeraVez(RiotId.parsear("Uno#LAS"), Plataforma.LA2);

        assertThat(resultado.yaImportado()).isFalse();
        assertThat(resultado.partidasNuevas()).isEqualTo(20);
        assertThat(partidasDe("puuid-uno")).isEqualTo(20);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM participante x JOIN partida p ON p.id = x.partida_id "
                + "WHERE p.riot_id = ?", Integer.class, ids.getFirst())).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT ultima_actualizacion IS NOT NULL FROM perfil WHERE puuid = 'puuid-uno'",
                Boolean.class)).isTrue();
    }

    @Test
    void buscarDeNuevoNoReimportaNiDuplica() {
        cuenta("Dos", "LAS", "puuid-dos");
        partidas("puuid-dos", "2", 20);
        importacion.importarPrimeraVez(RiotId.parsear("Dos#LAS"), Plataforma.LA2);
        riot.resetRequests();

        var resultado = importacion.importarPrimeraVez(RiotId.parsear("Dos#LAS"), Plataforma.LA2);

        assertThat(resultado.yaImportado()).isTrue();
        assertThat(resultado.partidasNuevas()).isZero();
        assertThat(partidasDe("puuid-dos")).isEqualTo(20);
        riot.verify(0, getRequestedFor(urlPathMatching("/lol/match/v5/.*")));
    }

    @Test
    void elPerfilQuedaConElRiotIdQueDevuelveRiot() {
        cuenta("Mayus", "LAS", "puuid-mayus");
        partidas("puuid-mayus", "13", 1);
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/mayus/las"))
                .willReturn(okJson("{\"puuid\":\"puuid-mayus\",\"gameName\":\"Mayus\",\"tagLine\":\"LAS\"}")));

        importacion.importarPrimeraVez(RiotId.parsear("mayus#las"), Plataforma.LA2);

        assertThat(jdbc.queryForObject("SELECT nombre_juego || '#' || etiqueta FROM perfil WHERE puuid = 'puuid-mayus'",
                String.class)).isEqualTo("Mayus#LAS");
    }

    @Test
    void conMenosDeVeintePartidasImportaTodas() {
        cuenta("Tres", "LAS", "puuid-tres");
        partidas("puuid-tres", "3", 7);

        var resultado = importacion.importarPrimeraVez(RiotId.parsear("Tres#LAS"), Plataforma.LA2);

        assertThat(resultado.partidasNuevas()).isEqualTo(7);
        assertThat(partidasDe("puuid-tres")).isEqualTo(7);
    }

    @Test
    void unRiotIdInexistenteNoCreaNadaYNoSeVuelveAPreguntar() {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-riot-id/Nadie/XYZ")).willReturn(aResponse().withStatus(404)));
        int perfilesAntes = jdbc.queryForObject("SELECT count(*) FROM perfil", Integer.class);

        assertThatThrownBy(() -> importacion.importarPrimeraVez(RiotId.parsear("Nadie#XYZ"), Plataforma.LA2))
                .isInstanceOf(IngestaException.PerfilNoEncontrado.class);
        assertThatThrownBy(() -> importacion.importarPrimeraVez(RiotId.parsear("nadie#xyz"), Plataforma.LA2))
                .isInstanceOf(IngestaException.PerfilNoEncontrado.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM perfil", Integer.class)).isEqualTo(perfilesAntes);
        riot.verify(1, getRequestedFor(urlPathMatching("/riot/account/v1/accounts/by-riot-id/.*")));
    }

    @Test
    void unFalloAMitadConservaPartidasCompletasYSeCompletaAlReintentar() {
        cuenta("Cuatro", "LAS", "puuid-cuatro");
        List<String> ids = partidas("puuid-cuatro", "4", 5);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(2))).willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> importacion.importarPrimeraVez(RiotId.parsear("Cuatro#LAS"), Plataforma.LA2))
                .isInstanceOf(IngestaException.Reintentable.class);

        // Las dos primeras quedaron enteras; ninguna a medias; el Perfil sin Actualización.
        assertThat(partidasDe("puuid-cuatro")).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM partida p WHERE p.riot_id LIKE 'LA2!_04%' ESCAPE '!'
                   AND (SELECT count(*) FROM participante x WHERE x.partida_id = p.id) <> 10""", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT ultima_actualizacion FROM perfil WHERE puuid = 'puuid-cuatro'",
                java.sql.Timestamp.class)).isNull();

        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(2)))
                .willReturn(okJson(PartidasDePrueba.json(ids.get(2), "puuid-cuatro", 420, 10))));
        var resultado = importacion.importarPrimeraVez(RiotId.parsear("Cuatro#LAS"), Plataforma.LA2);

        assertThat(resultado.partidasNuevas()).isEqualTo(3);
        assertThat(partidasDe("puuid-cuatro")).isEqualTo(5);
        assertThat(perfilesCon("puuid-cuatro")).isEqualTo(1);
    }

    @Test
    void unaPartidaQueNoCumpleElModeloSeDescartaYElRestoSeGuarda() {
        cuenta("Cinco", "LAS", "puuid-cinco");
        List<String> ids = partidas("puuid-cinco", "5", 3);
        // 5v5 con 9 jugadores: la base la rechaza entera.
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(1)))
                .willReturn(okJson(PartidasDePrueba.json(ids.get(1), "puuid-cinco", 420, 9))));

        var resultado = importacion.importarPrimeraVez(RiotId.parsear("Cinco#LAS"), Plataforma.LA2);

        assertThat(resultado.partidasNuevas()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM partida WHERE riot_id = ?", Integer.class, ids.get(1))).isZero();
    }

    @Test
    void dosImportacionesEnParaleloQueCompartenJugadoresNuevosNoChocan() throws Exception {
        cuenta("Siete", "LAS", "puuid-siete");
        cuenta("Ocho", "LAS", "puuid-ocho");
        // Las 20 Partidas de cada uno tienen a los mismos 9 jugadores nuevos.
        List<String> deSiete = partidasCompartidas("puuid-siete", "7", 20, "compartido");
        List<String> deOcho = partidasCompartidas("puuid-ocho", "8", 20, "compartido");
        // Demora en la primera Partida de cada uno: los dos hilos llegan juntos a guardar a los
        // mismos jugadores nuevos, así que las transacciones se superponen siempre.
        demorar(deSiete.getFirst(), "puuid-siete", "compartido");
        demorar(deOcho.getFirst(), "puuid-ocho", "compartido");

        try (var hilos = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a = hilos.submit(() -> importacion.importarPrimeraVez(RiotId.parsear("Siete#LAS"), Plataforma.LA2));
            var b = hilos.submit(() -> importacion.importarPrimeraVez(RiotId.parsear("Ocho#LAS"), Plataforma.LA2));
            assertThat(a.get().partidasNuevas()).isEqualTo(20);
            assertThat(b.get().partidasNuevas()).isEqualTo(20);
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM perfil WHERE puuid LIKE 'compartido-j%'", Integer.class))
                .isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM participante x JOIN perfil p ON p.id = x.perfil_id "
                + "WHERE p.puuid = 'compartido-j1'", Integer.class)).isEqualTo(40);
    }

    @Test
    void dosBusquedasSimultaneasDelMismoPerfilImportanUnaSolaVez() throws Exception {
        cuenta("Nueve", "LAS", "puuid-nueve");
        List<String> deNueve = partidas("puuid-nueve", "9", 20);
        demorar(deNueve.getFirst(), "puuid-nueve");

        try (var hilos = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a = hilos.submit(() -> importacion.importarPrimeraVez(RiotId.parsear("Nueve#LAS"), Plataforma.LA2));
            var b = hilos.submit(() -> importacion.importarPrimeraVez(RiotId.parsear("Nueve#LAS"), Plataforma.LA2));
            assertThat(a.get().perfilId()).isEqualTo(b.get().perfilId());
        }

        assertThat(partidasDe("puuid-nueve")).isEqualTo(20);
        riot.verify(1, getRequestedFor(urlEqualTo("/lol/match/v5/matches/by-puuid/puuid-nueve/ids?start=0&count=20")));
    }

    @Test
    void unaPartidaSinDetalleEnRiotSeOmiteYLaImportacionTermina() {
        cuenta("Diez", "LAS", "puuid-diez");
        List<String> ids = partidas("puuid-diez", "10", 3);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(1))).willReturn(aResponse().withStatus(404)));

        var resultado = importacion.importarPrimeraVez(RiotId.parsear("Diez#LAS"), Plataforma.LA2);

        assertThat(resultado.partidasNuevas()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT ultima_actualizacion IS NOT NULL FROM perfil WHERE puuid = 'puuid-diez'",
                Boolean.class)).isTrue();
    }

    @Test
    void reencontrarUnPerfilEnOtraPartidaNoCambiaSuFechaDeModificacion() {
        cuenta("Once", "LAS", "puuid-once");
        partidasCompartidas("puuid-once", "11", 1, "repetido");
        importacion.importarPrimeraVez(RiotId.parsear("Once#LAS"), Plataforma.LA2);
        var antes = jdbc.queryForObject("SELECT actualizado_en FROM perfil WHERE puuid = 'repetido-j1'",
                java.sql.Timestamp.class);

        cuenta("Doce", "LAS", "puuid-doce");
        partidasCompartidas("puuid-doce", "12", 1, "repetido");
        importacion.importarPrimeraVez(RiotId.parsear("Doce#LAS"), Plataforma.LA2);

        assertThat(jdbc.queryForObject("SELECT actualizado_en FROM perfil WHERE puuid = 'repetido-j1'",
                java.sql.Timestamp.class)).isEqualTo(antes);
    }

    @Test
    void unaColaDesconocidaSeAgregaComoNoEvaluable() {
        cuenta("Seis", "LAS", "puuid-seis");
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/by-puuid/puuid-seis/ids?start=0&count=20"))
                .willReturn(okJson("[\"LA2_61\"]")));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_61"))
                .willReturn(okJson(PartidasDePrueba.json("LA2_61", "puuid-seis", 2400, 6))));

        importacion.importarPrimeraVez(RiotId.parsear("Seis#LAS"), Plataforma.LA2);

        assertThat(jdbc.queryForObject("SELECT evaluable FROM cola WHERE id = 2400", Boolean.class)).isFalse();
        assertThat(partidasDe("puuid-seis")).isEqualTo(1);
    }

    // --- rango (KAN-39) -------------------------------------

    private void rango(String puuid, String json) {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/" + puuid)).willReturn(okJson(json)));
    }

    private int registrosDeRango(String puuid) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM rango_registro r JOIN perfil p ON p.id = r.perfil_id WHERE p.puuid = ?""",
                Integer.class, puuid);
    }

    @Test
    void laBusquedaRegistraElRangoConUnaSolaLlamadaYSoloDelBuscado() {
        cuenta("Rango", "LAS", "puuid-rango");
        List<String> ids = partidas("puuid-rango", "71", 3);
        rango("puuid-rango", """
                [{"queueType":"RANKED_SOLO_5x5","tier":"GOLD","rank":"II","leaguePoints":45,"wins":30,"losses":25},
                 {"queueType":"RANKED_TFT","tier":"GOLD","rank":"I","leaguePoints":1,"wins":1,"losses":1}]""");

        importacion.importarPrimeraVez(RiotId.parsear("Rango#LAS"), Plataforma.LA2);

        riot.verify(1, getRequestedFor(urlPathMatching("/lol/league/v4/entries/by-puuid/.*")));
        assertThat(jdbc.queryForMap("""
                SELECT r.cola_id, r.tier_codigo, r.division, r.lp, r.victorias, r.derrotas
                  FROM rango_registro r JOIN perfil p ON p.id = r.perfil_id WHERE p.puuid = 'puuid-rango'"""))
                .containsEntry("cola_id", 420).containsEntry("tier_codigo", "GOLD").containsEntry("division", "II")
                .containsEntry("lp", 45).containsEntry("victorias", 30).containsEntry("derrotas", 25);
        String otro = ids.getFirst().toLowerCase().replace('_', '-') + "-j1";
        assertThat(registrosDeRango(otro)).isZero();
    }

    @Test
    void unFalloDeLeagueNoRompeLaBusqueda() {
        cuenta("SinLiga", "LAS", "puuid-sin-liga");
        partidas("puuid-sin-liga", "72", 2);
        riot.stubFor(get(urlEqualTo("/lol/league/v4/entries/by-puuid/puuid-sin-liga")).willReturn(aResponse().withStatus(503)));

        var resultado = importacion.importarPrimeraVez(RiotId.parsear("SinLiga#LAS"), Plataforma.LA2);

        assertThat(resultado.partidasNuevas()).isEqualTo(2);
        assertThat(registrosDeRango("puuid-sin-liga")).isZero();
        assertThat(jdbc.queryForObject("SELECT ultima_actualizacion IS NOT NULL FROM perfil WHERE puuid = 'puuid-sin-liga'",
                Boolean.class)).isTrue();
    }

    @Test
    void unaImportacionConPartidasNuevasGuardaUnSoloSnapshotDeRango() {
        cuenta("Snap", "LAS", "puuid-snap");
        partidas("puuid-snap", "73", 3);
        rango("puuid-snap", """
                [{"queueType":"RANKED_SOLO_5x5","tier":"SILVER","rank":"I","leaguePoints":80,"wins":10,"losses":9}]""");

        importacion.importarPrimeraVez(RiotId.parsear("Snap#LAS"), Plataforma.LA2);

        assertThat(registrosDeRango("puuid-snap")).isEqualTo(1);
    }

    @Test
    void unCorteAMitadRegistraElSnapshotConUnaSolaLlamadaALeague() {
        cuenta("SnapCorte", "LAS", "puuid-snap-corte");
        List<String> ids = partidas("puuid-snap-corte", "74", 4);
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + ids.get(2))).willReturn(aResponse().withStatus(503)));
        rango("puuid-snap-corte", """
                [{"queueType":"RANKED_SOLO_5x5","tier":"SILVER","rank":"I","leaguePoints":80,"wins":10,"losses":9}]""");

        assertThatThrownBy(() -> importacion.importarPrimeraVez(RiotId.parsear("SnapCorte#LAS"), Plataforma.LA2))
                .isInstanceOf(IngestaException.Reintentable.class);

        assertThat(partidasDe("puuid-snap-corte")).isEqualTo(2);
        assertThat(registrosDeRango("puuid-snap-corte")).isEqualTo(1);
        riot.verify(1, getRequestedFor(urlPathMatching("/lol/league/v4/entries/by-puuid/.*")));
    }

    // --- ícono y nivel desde Summoner-v4 (KAN-56) ---------------------------

    private static final String INVOCADOR = "/lol/summoner/v4/summoners/by-puuid/";

    private void invocador(String puuid, int icono, int nivel) {
        riot.stubFor(get(urlEqualTo(INVOCADOR + puuid))
                .willReturn(okJson("{\"puuid\":\"" + puuid + "\",\"profileIconId\":" + icono + ",\"summonerLevel\":" + nivel + "}")));
    }

    private Map<String, Object> iconoYNivel(String puuid) {
        return jdbc.queryForMap("SELECT icono_id, nivel_invocador FROM perfil WHERE puuid = ?", puuid);
    }

    /** Simula que la última consulta fue hace más de 10 minutos. */
    private void vencerVentana(String puuid) {
        jdbc.update("UPDATE perfil SET invocador_consultado_en = now() - interval '11 minutes' WHERE puuid = ?", puuid);
    }

    @Test
    void laBusquedaPideIconoYNivelASummonerUnaVezYLosGuarda() {
        cuenta("Icono", "LAS", "puuid-icono");
        partidas("puuid-icono", "73", 2);
        invocador("puuid-icono", 4568, 312);

        importacion.importarPrimeraVez(RiotId.parsear("Icono#LAS"), Plataforma.LA2);

        riot.verify(1, getRequestedFor(urlEqualTo(INVOCADOR + "puuid-icono")));
        assertThat(iconoYNivel("puuid-icono")).containsEntry("icono_id", 4568).containsEntry("nivel_invocador", 312);
    }

    @Test
    void unPerfilViejoSinIconoQuedaRellenoAlBuscarloDeNuevoYNoSeVuelveAPedirDentroDeLaVentana() {
        cuenta("Viejo", "LAS", "puuid-viejo");
        partidas("puuid-viejo", "74", 1);
        importacion.importarPrimeraVez(RiotId.parsear("Viejo#LAS"), Plataforma.LA2);
        // Como un Perfil anterior a KAN-56: sin ícono y sin consulta registrada.
        jdbc.update("UPDATE perfil SET icono_id = NULL, nivel_invocador = NULL, invocador_consultado_en = NULL WHERE puuid = 'puuid-viejo'");
        invocador("puuid-viejo", 29, 87);
        riot.resetRequests();

        importacion.importarPrimeraVez(RiotId.parsear("Viejo#LAS"), Plataforma.LA2);
        importacion.importarPrimeraVez(RiotId.parsear("Viejo#LAS"), Plataforma.LA2);

        riot.verify(1, getRequestedFor(urlEqualTo(INVOCADOR + "puuid-viejo")));
        assertThat(iconoYNivel("puuid-viejo")).containsEntry("icono_id", 29).containsEntry("nivel_invocador", 87);
    }

    @Test
    void unFalloDeSummonerNoRompeLaBusquedaNiBorraElIconoNiLoguea(CapturedOutput salida) {
        cuenta("Falla", "LAS", "puuid-falla-icono");
        partidas("puuid-falla-icono", "75", 1);
        invocador("puuid-falla-icono", 10, 20);
        importacion.importarPrimeraVez(RiotId.parsear("Falla#LAS"), Plataforma.LA2);

        for (int estado : new int[] {429, 500, 404}) {
            vencerVentana("puuid-falla-icono");
            riot.stubFor(get(urlEqualTo(INVOCADOR + "puuid-falla-icono"))
                    .willReturn(aResponse().withStatus(estado).withHeader("Retry-After", "0")));

            var resultado = importacion.importarPrimeraVez(RiotId.parsear("Falla#LAS"), Plataforma.LA2);

            assertThat(resultado.perfilId()).isPositive();
            assertThat(iconoYNivel("puuid-falla-icono")).containsEntry("icono_id", 10).containsEntry("nivel_invocador", 20);
        }
        assertThat(salida.getAll()).doesNotContain("puuid-falla-icono").doesNotContain("Falla#LAS");
    }

    @Test
    void unIconoFueraDeRangoOAusenteNoPisaElGuardado() {
        cuenta("Rango", "EUW", "puuid-icono-raro");
        partidas("puuid-icono-raro", "76", 1);
        invocador("puuid-icono-raro", 7, 30);
        importacion.importarPrimeraVez(RiotId.parsear("Rango#EUW"), Plataforma.LA2);
        vencerVentana("puuid-icono-raro");
        invocador("puuid-icono-raro", -1, 31);

        importacion.importarPrimeraVez(RiotId.parsear("Rango#EUW"), Plataforma.LA2);

        assertThat(iconoYNivel("puuid-icono-raro")).containsEntry("icono_id", 7).containsEntry("nivel_invocador", 31);

        // Sin el campo profileIconId: tampoco pisa el ícono guardado.
        vencerVentana("puuid-icono-raro");
        riot.stubFor(get(urlEqualTo(INVOCADOR + "puuid-icono-raro")).willReturn(okJson("{\"summonerLevel\":32}")));

        importacion.importarPrimeraVez(RiotId.parsear("Rango#EUW"), Plataforma.LA2);

        assertThat(iconoYNivel("puuid-icono-raro")).containsEntry("icono_id", 7).containsEntry("nivel_invocador", 32);
    }

    // --- KAN-45: ítems, hechizos, runas, nivel y objetivos --------------------------------

    @Autowired
    IngestaRepositorio repositorio;

    @Autowired
    PlatformTransactionManager transacciones;

    /** Como la app: una transacción por Partida (el chequeo de Participantes corre al confirmar). */
    private Optional<Long> guardar(PartidaImportada p) {
        return new TransactionTemplate(transacciones)
                .execute(estado -> repositorio.guardarPartida(p));
    }

    private void completas(List<String> ids, String puuid) {
        for (String id : ids) {
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id))
                    .willReturn(okJson(PartidasDePrueba.jsonCompleto(id, puuid, null, PartidasDePrueba.EQUIPOS))));
        }
    }

    private int filas(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void unaPartidaNuevaGuardaSusItemsHechizosRunasNivelYObjetivos() {
        cuenta("Items", "LAS", "puuid-items");
        List<String> ids = partidas("puuid-items", "45", 1);
        completas(ids, "puuid-items");

        importacion.importarPrimeraVez(RiotId.parsear("Items#LAS"), Plataforma.LA2);

        String partida = ids.getFirst();
        assertThat(filas("""
                SELECT count(*) FROM participante x JOIN partida p ON p.id = x.partida_id
                 WHERE p.riot_id = ? AND x.hechizo1 = 4 AND x.hechizo2 = 14 AND x.runa_principal = 8005
                   AND x.estilo_secundario = 8100 AND x.nivel_campeon = 16""", partida)).isEqualTo(10);
        // 4 slots ocupados por jugador (0, 1, 3 y la baratija); los vacíos no tienen fila.
        assertThat(jdbc.queryForList("""
                SELECT i.slot || ':' || i.item_id FROM participante_item i JOIN participante x ON x.id = i.participante_id
                  JOIN perfil f ON f.id = x.perfil_id WHERE f.puuid = 'puuid-items' ORDER BY i.slot""", String.class))
                .containsExactly("0:3006", "1:3031", "3:6672", "6:3340");
        assertThat(filas("""
                SELECT count(*) FROM participante_item i JOIN participante x ON x.id = i.participante_id
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = ?""", partida)).isEqualTo(40);
        assertThat(jdbc.queryForList("""
                SELECT e.equipo || ':' || e.torres || '/' || e.inhibidores || '/' || e.dragones || '/' || e.heraldos
                       || '/' || e.barones
                  FROM equipo_partida e JOIN partida p ON p.id = e.partida_id WHERE p.riot_id = ? ORDER BY e.equipo""",
                String.class, partida)).containsExactly("100:8/1/3/1/1", "200:3/0/1/0/0");
    }

    @Test
    void guardarDosVecesLaMismaPartidaNoDuplicaItemsNiEquipos() {
        PartidaImportada p = MapeoPartida.mapear("LA2_46000", Plataforma.LA2, PartidasDePrueba.leer(
                PartidasDePrueba.jsonCompleto("LA2_46000", "puuid-doble", null, PartidasDePrueba.EQUIPOS))).orElseThrow();

        assertThat(guardar(p)).isPresent();
        assertThat(guardar(p)).isEmpty();

        assertThat(filas("""
                SELECT count(*) FROM participante_item i JOIN participante x ON x.id = i.participante_id
                  JOIN partida p ON p.id = x.partida_id WHERE p.riot_id = 'LA2_46000'""")).isEqualTo(40);
        assertThat(filas("""
                SELECT count(*) FROM equipo_partida e JOIN partida p ON p.id = e.partida_id
                 WHERE p.riot_id = 'LA2_46000'""")).isEqualTo(2);
    }

    @Test
    void laImportacionGuardaLosBaneosSinRepetirYUnDatoRaroNoHacePerderLaPartida() {
        String[] equipos = {"[{\"teamId\":100,\"bans\":[{\"championId\":17,\"pickTurn\":1},{\"championId\":-1}]},"
                + "{\"teamId\":200,\"bans\":[{\"championId\":17},{\"championId\":11}]}]",
                PartidasDePrueba.EQUIPOS, "[{\"teamId\":100,\"bans\":\"x\"},{\"teamId\":200,\"bans\":[]}]"};
        for (int i = 0; i < equipos.length; i++) {
            String id = "LA2_4900" + i;
            assertThat(guardar(MapeoPartida.mapear(id, Plataforma.LA2, PartidasDePrueba.leer(
                    PartidasDePrueba.jsonCompleto(id, "puuid-baneos", null, equipos[i]))).orElseThrow())).isPresent();
        }

        assertThat(jdbc.queryForList("SELECT COALESCE(baneos::text, 'sin dato') FROM partida "
                + "WHERE riot_id LIKE 'LA2_4900_' ORDER BY riot_id", String.class))
                .containsExactly("{11,17}", "{}", "sin dato");
    }

    @Test
    void unaPartidaSinLosDatosNuevosSeGuardaConNulosYSinFilasHijas() {
        cuenta("Vieja", "LAS", "puuid-vieja");
        List<String> ids = partidas("puuid-vieja", "47", 1);       // JSON sin ítems, runas ni teams

        importacion.importarPrimeraVez(RiotId.parsear("Vieja#LAS"), Plataforma.LA2);

        assertThat(filas("""
                SELECT count(*) FROM participante x JOIN partida p ON p.id = x.partida_id
                 WHERE p.riot_id = ? AND x.hechizo1 IS NULL AND x.hechizo2 IS NULL AND x.runa_principal IS NULL
                   AND x.estilo_secundario IS NULL AND x.nivel_campeon IS NULL""", ids.getFirst())).isEqualTo(10);
        assertThat(filas("SELECT count(*) FROM partida WHERE riot_id = ? AND baneos IS NULL", ids.getFirst()))
                .isEqualTo(1);
        assertThat(filas("""
                SELECT (SELECT count(*) FROM participante_item i JOIN participante x ON x.id = i.participante_id
                          WHERE x.partida_id = p.id)
                     + (SELECT count(*) FROM equipo_partida e WHERE e.partida_id = p.id)
                  FROM partida p WHERE p.riot_id = ?""", ids.getFirst())).isZero();
    }

    @Test
    void borrarUnaPartidaBorraSusItemsYSusEquipos() {
        PartidaImportada p = MapeoPartida.mapear("LA2_48000", Plataforma.LA2, PartidasDePrueba.leer(
                PartidasDePrueba.jsonCompleto("LA2_48000", "puuid-borra", null, PartidasDePrueba.EQUIPOS))).orElseThrow();
        long partidaId = guardar(p).orElseThrow();
        assertThat(filas("SELECT count(*) FROM participante_item i JOIN participante x ON x.id = i.participante_id "
                + "WHERE x.partida_id = ?", partidaId)).isEqualTo(40);

        // Base de Testcontainers, descartable: la retención borra Partidas enteras.
        jdbc.update("DELETE FROM partida WHERE id = ?", partidaId);

        assertThat(filas("SELECT count(*) FROM participante WHERE partida_id = ?", partidaId)).isZero();
        assertThat(filas("SELECT count(*) FROM equipo_partida WHERE partida_id = ?", partidaId)).isZero();
        assertThat(filas("SELECT count(*) FROM participante_item i WHERE NOT EXISTS "
                + "(SELECT 1 FROM participante x WHERE x.id = i.participante_id)")).isZero();
    }
}
