package com.genlol.api.apex;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Array;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.Dormidor;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotClienteProperties;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** El Resumen Apex (KAN-101) contra Postgres real (Testcontainers) y un Riot falso (WireMock). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ApexResumenIT {

    private static final String CLAVE = "RGAPI-clave-secreta-resumen";
    private static final Instant AHORA = Instant.parse("2026-12-16T12:00:00Z");
    private static final String P1 = "puuid-secreto-1111111111111111111";
    private static final String P2 = "puuid-secreto-2222222222222222222";
    private static final String P3 = "puuid-secreto-3333333333333333333";
    private static final String Q1 = "puuid-secreto-4444444444444444444";

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApexRepositorio repositorio;

    @Autowired
    PlatformTransactionManager tm;

    private final AtomicReference<Instant> ahora = new AtomicReference<>(AHORA);
    private final Clock reloj = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora.get();
        }
    };

    @BeforeEach
    @AfterEach
    void limpiar() {
        riot.resetAll();
        ahora.set(AHORA);
        jdbc.update("UPDATE apex_estado SET snapshot_publicado_id = NULL, actualizado_en = NULL, "
                + "refresco_tomado_en = NULL, fallas_consecutivas = 0, proximo_intento_en = NULL, "
                + "enriquecimiento_tomado_en = NULL");
        jdbc.update("DELETE FROM apex_snapshot");
        jdbc.update("DELETE FROM apex_jugador");        // el resumen se va en cascada
        jdbc.update("UPDATE apex_resumen_estado SET tomado_en = NULL, turno = 0");
    }

    private ApexSnapshotService servicio() {
        var props = new RiotClienteProperties(riot.baseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2), 0,
                Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130),
                List.of(new RiotClienteProperties.Limite(100, Duration.ofSeconds(1))), 5, Duration.ofSeconds(30));
        RiotClient cliente = new RiotClient(CLAVE, props, reloj, Dormidor.REAL);
        var resumen = new ApexResumenService(cliente, repositorio, reloj, true, Duration.ofDays(3),
                Duration.ofMinutes(1), 10, 5, Runnable::run);
        var lectura = new TransactionTemplate(tm);
        lectura.setReadOnly(true);
        lectura.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return new ApexSnapshotService(cliente, repositorio, lectura, reloj, Duration.ofHours(1), Duration.ofMinutes(5),
                Runnable::run, null, resumen);
    }

    private void publicar(String region, int cola, FilaApex... filas) {
        jdbc.update("UPDATE apex_estado SET refresco_tomado_en = ? WHERE region_codigo = ? AND cola_id = ?",
                Timestamp.from(AHORA), region, cola);
        repositorio.publicar(region, cola, List.of(filas), AHORA, AHORA);
    }

    private void publicarSoloDuo() {
        publicar("la2", 420, fila(P3, "MASTER", 50), fila(P1, "CHALLENGER", 900), fila(P2, "GRANDMASTER", 500));
    }

    private static FilaApex fila(String puuid, String tier, int lp) {
        return new FilaApex(puuid, new EntradaApex(tier, lp, null, 10, 5, false, false, false, false));
    }

    private static String ids(String puuid) {
        return "/lol/match/v5/matches/by-puuid/" + puuid + "/ids?type=ranked&count=10";
    }

    /** Una Partida de Match-V5 con los campos que exige el cliente; solo la fila de {@code puuid} importa. */
    private static String detalle(String id, int cola, long inicio, String puuid, String rol, int campeon) {
        String base = "\"riotIdGameName\":\"n\",\"riotIdTagline\":\"t\",\"teamId\":100,\"win\":true,"
                + "\"gameEndedInEarlySurrender\":false,\"timePlayed\":1800,\"kills\":1,\"deaths\":1,\"assists\":1,"
                + "\"totalMinionsKilled\":1,\"neutralMinionsKilled\":1,\"goldEarned\":1,"
                + "\"totalDamageDealtToChampions\":1,\"visionScore\":1,\"damageDealtToObjectives\":1,"
                + "\"turretKills\":1,\"dragonKills\":1,\"baronKills\":1";
        return "{\"metadata\":{\"matchId\":\"" + id + "\",\"participants\":[\"" + puuid + "\"]},\"info\":{"
                + "\"platformId\":\"LA2\",\"queueId\":" + cola + ",\"gameStartTimestamp\":" + inicio
                + ",\"gameDuration\":1800,\"gameVersion\":\"26.1\",\"participants\":["
                + "{\"puuid\":\"otro-jugador\",\"teamPosition\":\"MIDDLE\",\"championId\":103," + base + "},"
                + "{\"puuid\":\"" + puuid + "\",\"teamPosition\":\"" + rol + "\",\"championId\":" + campeon + ","
                + base + "}]}}";
    }

    /** Diez partidas de Solo/Duo de {@code puuid}: 6 de TOP con el campeón 7 y 4 de JUNGLE con el 64. */
    private static void stubRanked(String puuid, String prefijo) {
        StringBuilder lista = new StringBuilder("[");
        for (int i = 1; i <= 10; i++) {
            String id = prefijo + "_" + i;
            lista.append(i > 1 ? "," : "").append("\"").append(id).append("\"");
            boolean top = i <= 6;
            riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/" + id)).willReturn(okJson(
                    detalle(id, 420, 1_700_000_000_000L + i, puuid, top ? "TOP" : "JUNGLE", top ? 7 : 64))));
        }
        riot.stubFor(get(urlEqualTo(ids(puuid))).willReturn(okJson(lista.append("]").toString())));
    }

    private int resumenes() {
        return jdbc.queryForObject("SELECT count(*) FROM apex_resumen", Integer.class);
    }

    private int detallesPedidos() {
        return riot.findAll(getRequestedFor(urlPathMatching("/lol/match/v5/matches/(?!by-puuid).*"))).size();
    }

    private List<String> lista(String columna, String puuid) {
        return jdbc.queryForObject("SELECT " + columna + " FROM apex_resumen WHERE puuid = ?", (rs, n) -> {
            Array a = rs.getArray(1);
            return Arrays.stream((Object[]) a.getArray()).map(String::valueOf).toList();
        }, puuid);
    }

    @Test
    void unCicloCompletoGuardaElResumenDelMejorPosicionadoYNoDejaRastroEnLosLogs(CapturedOutput salida) {
        publicarSoloDuo();
        stubRanked(P1, "LA2");

        servicio().leer(Plataforma.LA2);

        assertThat(resumenes()).isEqualTo(1);            // un solo jugador por ciclo
        assertThat(lista("roles", P1)).containsExactly("TOP", "JUNGLE");
        assertThat(lista("campeones", P1)).containsExactly("7", "64");
        assertThat(jdbc.queryForObject("SELECT partidas_analizadas FROM apex_resumen WHERE puuid = ?", Integer.class, P1))
                .isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT calculado_en FROM apex_resumen WHERE puuid = ?", Timestamp.class, P1)
                .toInstant()).isEqualTo(AHORA);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_jugador WHERE puuid = ? AND nombre_juego IS NULL",
                Integer.class, P1)).isEqualTo(1);
        riot.verify(1, getRequestedFor(urlEqualTo(ids(P1))));
        assertThat(detallesPedidos()).isEqualTo(10);
        assertThat(salida.getAll()).contains("Resumen Apex").doesNotContain(CLAVE).doesNotContain("puuid-secreto")
                .doesNotContain("LA2_1");
    }

    @Test
    void esIdempotenteRespetaElLeaseYElTtlYElRecalculoActualizaLaMismaFila() {
        publicarSoloDuo();
        stubRanked(P1, "LA2");
        stubRanked(P2, "LB2");
        jdbc.update("INSERT INTO apex_jugador (puuid, nombre_juego, etiqueta) VALUES (?, 'Faker', 'LAS')", P1);
        ApexSnapshotService servicio = servicio();

        servicio.leer(Plataforma.LA2);
        servicio.leer(Plataforma.LA2);       // el lease de 1 min sigue vigente: no hace nada
        assertThat(resumenes()).isEqualTo(1);
        assertThat(detallesPedidos()).isEqualTo(10);

        ahora.set(AHORA.plus(Duration.ofMinutes(2)));
        servicio.leer(Plataforma.LA2);       // P1 ya está calculado y vigente: sigue P2
        assertThat(resumenes()).isEqualTo(2);
        assertThat(lista("roles", P2)).containsExactly("TOP", "JUNGLE");

        ahora.set(AHORA.plus(Duration.ofMinutes(4)));
        servicio.leer(Plataforma.LA2);       // y luego P3, sin stub: falla con backoff
        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_resumen WHERE puuid = ?", Integer.class, P3)).isEqualTo(1);

        // Pasado el backoff y el TTL de 3 días: primero P3 (nunca tuvo resumen), después P1 se recalcula en la misma
        // fila y sin pisar el Riot ID.
        ahora.set(AHORA.plus(Duration.ofDays(4)));
        stubRanked(P3, "LC2");
        servicio.leer(Plataforma.LA2);
        assertThat(lista("roles", P3)).containsExactly("TOP", "JUNGLE");
        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_resumen WHERE puuid = ?", Integer.class, P3)).isZero();
        ahora.set(AHORA.plus(Duration.ofDays(4)).plus(Duration.ofMinutes(2)));
        servicio.leer(Plataforma.LA2);
        assertThat(resumenes()).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT calculado_en FROM apex_resumen WHERE puuid = ?", Timestamp.class, P1)
                .toInstant()).isEqualTo(ahora.get());
        assertThat(jdbc.queryForObject("SELECT nombre_juego FROM apex_jugador WHERE puuid = ?", String.class, P1))
                .isEqualTo("Faker");
    }

    @Test
    void unJugadorSinPartidasRankedQuedaConUnaFilaInsuficienteYNoVuelveACabeceraDeLaCola() {
        publicarSoloDuo();
        riot.stubFor(get(urlEqualTo(ids(P1))).willReturn(okJson("[]")));
        stubRanked(P2, "LB2");
        ApexSnapshotService servicio = servicio();

        servicio.leer(Plataforma.LA2);

        assertThat(resumenes()).isEqualTo(1);
        assertThat(lista("roles", P1)).isEmpty();
        assertThat(lista("campeones", P1)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT partidas_analizadas FROM apex_resumen WHERE puuid = ?", Integer.class, P1))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT calculado_en IS NOT NULL FROM apex_resumen WHERE puuid = ?", Boolean.class,
                P1)).isTrue();
        assertThat(detallesPedidos()).isZero();

        ahora.set(AHORA.plus(Duration.ofMinutes(2)));
        servicio.leer(Plataforma.LA2);
        riot.verify(1, getRequestedFor(urlEqualTo(ids(P1))));
        assertThat(lista("roles", P2)).containsExactly("TOP", "JUNGLE");
    }

    @Test
    void unaRespuesta429CortaSinFallaYElCicloSiguienteRetomaAlMismoJugador() {
        publicarSoloDuo();
        stubRanked(P1, "LA2");
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_4"))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "30")));
        ApexSnapshotService servicio = servicio();

        servicio.leer(Plataforma.LA2);

        assertThat(resumenes()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_jugador", Integer.class)).isZero();

        ahora.set(AHORA.plus(Duration.ofMinutes(2)));
        riot.stubFor(get(urlEqualTo("/lol/match/v5/matches/LA2_4"))
                .willReturn(okJson(detalle("LA2_4", 420, 1L, P1, "TOP", 7))));
        servicio.leer(Plataforma.LA2);

        assertThat(resumenes()).isEqualTo(1);
        assertThat(lista("roles", P1)).containsExactly("TOP", "JUNGLE");
        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_resumen WHERE puuid = ?", Integer.class, P1)).isZero();
    }

    @Test
    void un404SumaFallaConBackoffPropioYSacaAlJugadorDelCiclo() {
        publicarSoloDuo();
        riot.stubFor(get(urlEqualTo(ids(P1))).willReturn(aResponse().withStatus(404)));
        stubRanked(P2, "LB2");
        ApexSnapshotService servicio = servicio();

        servicio.leer(Plataforma.LA2);

        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_resumen WHERE puuid = ?", Integer.class, P1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT proximo_intento_en FROM apex_resumen WHERE puuid = ?", Timestamp.class, P1)
                .toInstant()).isEqualTo(AHORA.plus(Duration.ofMinutes(10)));
        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_jugador WHERE puuid = ?", Integer.class, P1)).isZero();

        ahora.set(AHORA.plus(Duration.ofMinutes(2)));
        servicio.leer(Plataforma.LA2);
        assertThat(lista("roles", P2)).containsExactly("TOP", "JUNGLE");
        riot.verify(1, getRequestedFor(urlEqualTo(ids(P1))));
    }

    @Test
    void alternaLasRegionesPorTurnos() {
        publicarSoloDuo();
        publicar("la1", 420, fila(Q1, "MASTER", 10));
        stubRanked(P1, "LA2");
        stubRanked(P2, "LB2");
        stubRanked(Q1, "LC2");
        ApexSnapshotService servicio = servicio();

        servicio.leer(Plataforma.LA2);       // turno 0: LA2
        assertThat(resumenes()).isEqualTo(1);
        ahora.set(AHORA.plus(Duration.ofMinutes(2)));
        servicio.leer(Plataforma.LA2);       // turno 1: LA1, aunque en LA2 queden pendientes
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_resumen WHERE puuid = ?", Integer.class, Q1)).isEqualTo(1);
        ahora.set(AHORA.plus(Duration.ofMinutes(4)));
        servicio.leer(Plataforma.LA2);       // turnos 2 y 3 sin jugadores: vuelve a LA2
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_resumen WHERE puuid = ?", Integer.class, P2)).isEqualTo(1);
    }
}
