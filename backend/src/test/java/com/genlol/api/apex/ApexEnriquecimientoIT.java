package com.genlol.api.apex;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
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

/** El enriquecimiento Apex (KAN-90) contra Postgres real (Testcontainers) y un Riot falso (WireMock). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ApexEnriquecimientoIT {

    private static final String CLAVE = "RGAPI-clave-secreta-enriquecimiento";
    private static final Instant AHORA = Instant.parse("2026-12-16T12:00:00Z");
    private static final String P1 = "puuid-secreto-1111111111111111111";
    private static final String P2 = "puuid-secreto-2222222222222222222";
    private static final String P3 = "puuid-secreto-3333333333333333333";

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApexRepositorio repositorio;

    @Autowired
    PlatformTransactionManager tm;

    /** Reloj movible: sirve al cliente de Riot (bloqueo por 429) y a los servicios (lease y TTL). */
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
        jdbc.update("DELETE FROM apex_jugador");
    }

    private ApexSnapshotService servicio() {
        var props = new RiotClienteProperties(riot.baseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2), 0,
                Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130),
                List.of(new RiotClienteProperties.Limite(20, Duration.ofSeconds(1))), 5, Duration.ofSeconds(30));
        RiotClient cliente = new RiotClient(CLAVE, props, reloj, Dormidor.REAL);
        var enriquecimiento = new ApexEnriquecimientoService(cliente, repositorio, reloj, 10, Duration.ofDays(7),
                Duration.ofMinutes(2), Runnable::run);
        var lectura = new TransactionTemplate(tm);
        lectura.setReadOnly(true);
        lectura.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        // Ejecutores directos: todo corre en el hilo del test, para poder verificarlo.
        return new ApexSnapshotService(cliente, repositorio, lectura, reloj, Duration.ofHours(1), Duration.ofMinutes(5),
                Runnable::run, enriquecimiento);
    }

    private void publicarSoloDuo() {
        Timestamp tomado = Timestamp.from(AHORA);
        jdbc.update("UPDATE apex_estado SET refresco_tomado_en = ? WHERE region_codigo = 'la2' AND cola_id = 420", tomado);
        repositorio.publicar("la2", 420, List.of(fila(P3, "MASTER", 50), fila(P1, "CHALLENGER", 900),
                fila(P2, "GRANDMASTER", 500)), AHORA, AHORA);
    }

    private static FilaApex fila(String puuid, String tier, int lp) {
        return new FilaApex(puuid, new EntradaApex(tier, lp, null, 10, 5, false, false, false, false));
    }

    private static void stubCuentaOk(String puuid, String nombre) {
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-puuid/" + puuid)).willReturn(okJson(
                "{\"puuid\":\"" + puuid + "\",\"gameName\":\"" + nombre + "\",\"tagLine\":\"LAS\"}")));
        riot.stubFor(get(urlEqualTo("/lol/summoner/v4/summoners/by-puuid/" + puuid))
                .willReturn(okJson("{\"profileIconId\":4321,\"summonerLevel\":600}")));
    }

    private static int llamadasACuentas() {
        return riot.findAll(getRequestedFor(com.github.tomakehurst.wiremock.client.WireMock
                .urlPathMatching("/riot/account/v1/accounts/by-puuid/.*"))).size();
    }

    private static JugadorApex jugador(SnapshotApex snapshot, String puuid) {
        return snapshot.jugadores().stream().filter(j -> j.puuid().equals(puuid)).findFirst().orElseThrow();
    }

    @Test
    void persisteElRiotIdYElIconoYLaLecturaLosDevuelve(CapturedOutput salida) {
        publicarSoloDuo();
        stubCuentaOk(P1, "Faker");
        stubCuentaOk(P2, "Chovy");
        stubCuentaOk(P3, "Caps");

        SnapshotApex snapshot = servicio().leer(Plataforma.LA2);

        for (String puuid : List.of(P1, P2, P3)) {
            JugadorApex j = jugador(snapshot, puuid);
            assertThat(j.nombreJuego()).isNotNull();
            assertThat(j.etiqueta()).isEqualTo("LAS");
            assertThat(j.iconoId()).isEqualTo(4321);
        }
        assertThat(jugador(snapshot, P1).nombreJuego()).isEqualTo("Faker");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_jugador WHERE consultado_en IS NOT NULL", Integer.class))
                .isEqualTo(3);
        // Flex no tiene snapshot publicado: no toma el lease ni llama a Riot por esa cola.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_estado WHERE enriquecimiento_tomado_en IS NOT NULL",
                Integer.class)).isEqualTo(1);
        assertThat(salida.getAll()).contains("Enriquecimiento Apex").doesNotContain(CLAVE)
                .doesNotContain("puuid-secreto").doesNotContain("Faker").doesNotContain("Chovy");
    }

    @Test
    void esIdempotenteUnSegundoCicloSinVencerElTtlNoLlamaARiot() {
        publicarSoloDuo();
        stubCuentaOk(P1, "Faker");
        stubCuentaOk(P2, "Chovy");
        stubCuentaOk(P3, "Caps");
        ApexSnapshotService servicio = servicio();
        servicio.leer(Plataforma.LA2);
        assertThat(llamadasACuentas()).isEqualTo(3);

        ahora.set(AHORA.plus(Duration.ofMinutes(3)));       // pasó el lease de 2 min, no el TTL de 7 días
        SnapshotApex snapshot = servicio.leer(Plataforma.LA2);

        assertThat(llamadasACuentas()).isEqualTo(3);
        riot.verify(3, getRequestedFor(com.github.tomakehurst.wiremock.client.WireMock
                .urlPathMatching("/lol/summoner/v4/summoners/by-puuid/.*")));
        assertThat(jugador(snapshot, P2).nombreJuego()).isEqualTo("Chovy");

        // Pasado el TTL vuelve a consultar, de nuevo en orden de posición.
        ahora.set(AHORA.plus(Duration.ofDays(8)));
        stubCuentaOk(P1, "FakerNuevo");
        servicio.leer(Plataforma.LA2);
        assertThat(jugador(servicio.leer(Plataforma.LA2), P1).nombreJuego()).isEqualTo("FakerNuevo");
    }

    @Test
    void unaRespuesta429DetieneElCicloYElSiguienteContinuaConLosPendientes() {
        publicarSoloDuo();
        stubCuentaOk(P1, "Faker");
        stubCuentaOk(P3, "Caps");
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-puuid/" + P2))
                .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "30")));
        ApexSnapshotService servicio = servicio();

        SnapshotApex primero = servicio.leer(Plataforma.LA2);

        assertThat(jugador(primero, P1).nombreJuego()).isEqualTo("Faker");
        assertThat(jugador(primero, P2).nombreJuego()).isNull();
        assertThat(jugador(primero, P3).nombreJuego()).isNull();       // el ciclo se cortó antes de llegar
        riot.verify(0, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-puuid/" + P3)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_jugador WHERE fallas > 0", Integer.class)).isZero();

        // Pasan el lease y el bloqueo del 429: el ciclo siguiente retoma P2 y P3, sin repetir a P1.
        ahora.set(AHORA.plus(Duration.ofMinutes(3)));
        stubCuentaOk(P2, "Chovy");
        SnapshotApex segundo = servicio.leer(Plataforma.LA2);

        assertThat(jugador(segundo, P2).nombreJuego()).isEqualTo("Chovy");
        assertThat(jugador(segundo, P3).nombreJuego()).isEqualTo("Caps");
        riot.verify(1, getRequestedFor(urlEqualTo("/riot/account/v1/accounts/by-puuid/" + P1)));
    }

    @Test
    void unDatoInvalidoNoPisaUnoGuardadoYElBackoffSacaAlJugadorDelCiclo() {
        publicarSoloDuo();
        stubCuentaOk(P1, "Faker");
        stubCuentaOk(P2, "Chovy");
        stubCuentaOk(P3, "Caps");
        ApexSnapshotService servicio = servicio();
        servicio.leer(Plataforma.LA2);

        // Refresco vencido: Riot responde 404 para P1 y un ícono fuera de rango para P2.
        ahora.set(AHORA.plus(Duration.ofDays(8)));
        riot.stubFor(get(urlEqualTo("/riot/account/v1/accounts/by-puuid/" + P1)).willReturn(aResponse().withStatus(404)));
        riot.stubFor(get(urlEqualTo("/lol/summoner/v4/summoners/by-puuid/" + P2))
                .willReturn(okJson("{\"profileIconId\":9999999,\"summonerLevel\":600}")));
        SnapshotApex snapshot = servicio.leer(Plataforma.LA2);

        assertThat(jugador(snapshot, P1).nombreJuego()).isEqualTo("Faker");
        assertThat(jugador(snapshot, P2).iconoId()).isEqualTo(4321);
        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_jugador WHERE puuid = ?", Integer.class, P1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT proximo_intento_en FROM apex_jugador WHERE puuid = ?", Timestamp.class, P1)
                .toInstant()).isEqualTo(ahora.get().plus(Duration.ofMinutes(10)));
        assertThat(repositorio.pendientesDeEnriquecer("la2", 420, ahora.get(), Duration.ofDays(7), 10)).isEmpty();
    }

    @Test
    void unSummonerQueDaNoEncontradoSeguidoHaceCrecerElBackoffAunqueAccountResponda() {
        publicarSoloDuo();
        stubCuentaOk(P1, "Faker");
        stubCuentaOk(P2, "Chovy");
        stubCuentaOk(P3, "Caps");
        riot.stubFor(get(urlEqualTo("/lol/summoner/v4/summoners/by-puuid/" + P1)).willReturn(aResponse().withStatus(404)));
        ApexSnapshotService servicio = servicio();

        servicio.leer(Plataforma.LA2);
        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_jugador WHERE puuid = ?", Integer.class, P1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT proximo_intento_en FROM apex_jugador WHERE puuid = ?", Timestamp.class, P1)
                .toInstant()).isEqualTo(ahora.get().plus(Duration.ofMinutes(10)));

        ahora.set(AHORA.plus(Duration.ofMinutes(11)));
        servicio.leer(Plataforma.LA2);

        assertThat(jdbc.queryForObject("SELECT fallas FROM apex_jugador WHERE puuid = ?", Integer.class, P1)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT proximo_intento_en FROM apex_jugador WHERE puuid = ?", Timestamp.class, P1)
                .toInstant()).isEqualTo(ahora.get().plus(Duration.ofMinutes(20)));
        assertThat(jdbc.queryForObject("SELECT nombre_juego FROM apex_jugador WHERE puuid = ?", String.class, P1))
                .isEqualTo("Faker");
    }
}
