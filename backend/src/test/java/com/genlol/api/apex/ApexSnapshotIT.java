package com.genlol.api.apex;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotClienteProperties;
import com.genlol.api.riot.Dormidor;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;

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
import org.testcontainers.junit.jupiter.Testcontainers;

/** El snapshot Apex contra Postgres real (Testcontainers) y un Riot falso (WireMock). */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ApexSnapshotIT {

    private static final String CLAVE = "RGAPI-clave-secreta-apex";
    private static final Instant AHORA = Instant.parse("2026-12-16T12:00:00Z");
    private static final String PUUID_A = "puuid-secreto-aaaaaaaaaaaaaaaaaaaa";
    private static final String PUUID_B = "puuid-secreto-bbbbbbbbbbbbbbbbbbbb";
    private static final String PUUID_C = "puuid-secreto-cccccccccccccccccccc";

    @RegisterExtension
    static WireMockExtension riot = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApexRepositorio repositorio;

    @Autowired
    PlatformTransactionManager tm;

    /** Publica como quien tiene el lease tomado en {@code ahora}. */
    private void publicarConLease(String region, int cola, List<FilaApex> filas, Instant ahora) {
        jdbc.update("UPDATE apex_estado SET refresco_tomado_en = ? WHERE region_codigo = ? AND cola_id = ?",
                java.sql.Timestamp.from(ahora), region, cola);
        repositorio.publicar(region, cola, filas, ahora, ahora);
    }

    @BeforeEach
    void limpiar() {
        riot.resetAll();
        jdbc.update("UPDATE apex_estado SET snapshot_publicado_id = NULL, actualizado_en = NULL, "
                + "refresco_tomado_en = NULL, fallas_consecutivas = 0, proximo_intento_en = NULL");
        jdbc.update("DELETE FROM apex_snapshot");
    }

    private ApexSnapshotService servicio() {
        var props = new RiotClienteProperties(riot.baseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(2), 0,
                Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130),
                List.of(new RiotClienteProperties.Limite(20, Duration.ofSeconds(1))), 5, Duration.ofSeconds(30));
        RiotClient cliente = new RiotClient(CLAVE, props, Clock.systemUTC(), Dormidor.REAL);
        // Ejecutor directo: el refresco corre en el hilo del test, para poder verificarlo.
        return new ApexSnapshotService(cliente, repositorio, lectura(), Clock.fixed(AHORA, java.time.ZoneOffset.UTC),
                Duration.ofHours(1), Duration.ofMinutes(5), Runnable::run);
    }

    private org.springframework.transaction.support.TransactionTemplate lectura() {
        var t = new org.springframework.transaction.support.TransactionTemplate(tm);
        t.setReadOnly(true);
        t.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return t;
    }

    private static String liga(String tier, String cola, String... puuids) {
        StringBuilder entradas = new StringBuilder();
        for (String puuid : puuids) {
            if (!entradas.isEmpty()) {
                entradas.append(',');
            }
            entradas.append("{\"puuid\":\"").append(puuid)
                    .append("\",\"leaguePoints\":250,\"rank\":\"I\",\"wins\":20,\"losses\":10,\"veteran\":false,")
                    .append("\"inactive\":false,\"freshBlood\":true,\"hotStreak\":false}");
        }
        return "{\"tier\":\"" + tier + "\",\"queue\":\"" + cola + "\",\"entries\":[" + entradas + "]}";
    }

    private void stubDeRiot(String colaRiot, String challenger, String grandmaster, String master) {
        riot.stubFor(get(urlEqualTo("/lol/league/v4/challengerleagues/by-queue/" + colaRiot)).willReturn(okJson(challenger)));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/grandmasterleagues/by-queue/" + colaRiot)).willReturn(okJson(grandmaster)));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/masterleagues/by-queue/" + colaRiot)).willReturn(okJson(master)));
    }

    private void stubsCompletos() {
        stubDeRiot("RANKED_SOLO_5x5", liga("CHALLENGER", "RANKED_SOLO_5x5", PUUID_A),
                liga("GRANDMASTER", "RANKED_SOLO_5x5", PUUID_B), liga("MASTER", "RANKED_SOLO_5x5"));
        stubDeRiot("RANKED_FLEX_SR", liga("CHALLENGER", "RANKED_FLEX_SR"),
                liga("GRANDMASTER", "RANKED_FLEX_SR", PUUID_B), liga("MASTER", "RANKED_FLEX_SR", PUUID_C));
    }

    @Test
    void laMigracionCreaLasTablasYSiembraLas8FilasDeEstado() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_estado", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForList("SELECT DISTINCT region_codigo FROM apex_estado", String.class))
                .containsExactlyInAnyOrder("la2", "la1", "na1", "br1");
        assertThat(jdbc.queryForList("SELECT DISTINCT cola_id FROM apex_estado", Integer.class))
                .containsExactlyInAnyOrder(420, 440);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_snapshot", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_entrada", Integer.class)).isZero();
    }

    @Test
    void persisteElSnapshotDeLasCuatroRegionesEnAmbasColasYCruzaPorPuuid() {
        stubsCompletos();
        ApexSnapshotService servicio = servicio();

        for (Plataforma region : ApexSnapshotService.REGIONES_APEX) {
            servicio.leer(region);      // dispara el refresco, que corre directo en este hilo
        }
        for (Plataforma region : ApexSnapshotService.REGIONES_APEX) {
            // Con el refresco ya publicado y reciente, la lectura devuelve el snapshot sin refrescar de nuevo.
            SnapshotApex snapshot = servicio.leer(region);

            assertThat(snapshot.solo()).isEqualTo(new EstadoColaApex(EstadoApex.DISPONIBLE, AHORA));
            assertThat(snapshot.flex()).isEqualTo(new EstadoColaApex(EstadoApex.DISPONIBLE, AHORA));
            assertThat(snapshot.jugadores()).extracting(JugadorApex::puuid).containsExactlyInAnyOrder(PUUID_A, PUUID_B, PUUID_C);
            JugadorApex a = jugador(snapshot, PUUID_A);
            assertThat(a.solo().tier()).isEqualTo("CHALLENGER");
            assertThat(a.flex()).isNull();
            JugadorApex b = jugador(snapshot, PUUID_B);
            assertThat(b.solo().tier()).isEqualTo("GRANDMASTER");
            assertThat(b.flex().tier()).isEqualTo("GRANDMASTER");
            assertThat(b.solo()).isEqualTo(new EntradaApex("GRANDMASTER", 250, "I", 20, 10, false, false, true, false));
            JugadorApex c = jugador(snapshot, PUUID_C);
            assertThat(c.solo()).isNull();
            assertThat(c.flex().tier()).isEqualTo("MASTER");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_snapshot", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_estado WHERE snapshot_publicado_id IS NOT NULL",
                Integer.class)).isEqualTo(8);
    }

    private static JugadorApex jugador(SnapshotApex snapshot, String puuid) {
        return snapshot.jugadores().stream().filter(j -> j.puuid().equals(puuid)).findFirst().orElseThrow();
    }

    private static FilaApex fila(String puuid, int lp) {
        return new FilaApex(puuid, new EntradaApex("MASTER", lp, null, 1, 1, false, false, false, false));
    }

    @Test
    void publicarReemplazaAlAnteriorYConservaSoloElNuevo() {
        publicarConLease("la2", 420, List.of(fila("a", 1), fila("b", 2)), AHORA);
        publicarConLease("la2", 420, List.of(fila("c", 3)), AHORA.plusSeconds(10));
        publicarConLease("na1", 420, List.of(fila("d", 4)), AHORA);      // otra región no se toca

        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_snapshot WHERE region_codigo = 'la2' AND cola_id = 420",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT puuid FROM apex_entrada e JOIN apex_snapshot s ON s.id = e.snapshot_id "
                + "WHERE s.region_codigo = 'la2'", String.class)).containsExactly("c");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_snapshot", Integer.class)).isEqualTo(2);
        assertThat(repositorio.jugadores("la2")).extracting(JugadorApex::puuid).containsExactly("c");
    }

    @Test
    void unaPublicacionQueFallaAMitadDejaIntactoElAnterior() {
        publicarConLease("la2", 420, List.of(fila("viejo", 1)), AHORA);

        // PUUID repetido: rompe la clave primaria a mitad del insert de entradas.
        assertThatThrownBy(() -> publicarConLease("la2", 420, List.of(fila("x", 1), fila("x", 2)), AHORA.plusSeconds(60)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_snapshot", Integer.class)).isEqualTo(1);
        assertThat(repositorio.jugadores("la2")).extracting(JugadorApex::puuid).containsExactly("viejo");
        assertThat(repositorio.estados("la2").get(ColaApex.SOLO))
                .isEqualTo(new EstadoColaApex(EstadoApex.DISPONIBLE, AHORA));
    }

    @Test
    void quienPierdeElLeaseNoPublicaNiPisaElEstadoDelQueLoTomoDespues() {
        Duration ttl = Duration.ofHours(1);
        Duration lease = Duration.ofMinutes(5);
        Instant tomadoA = AHORA;
        Instant tomadoB = AHORA.plus(Duration.ofMinutes(6));
        assertThat(repositorio.tomarRefresco("la2", 420, tomadoA, ttl, lease)).isTrue();
        assertThat(repositorio.tomarRefresco("la2", 420, tomadoB, ttl, lease)).isTrue();      // venció A, toma B

        assertThatThrownBy(() -> repositorio.publicar("la2", 420, List.of(fila("a", 1)), tomadoB, tomadoA))
                .hasMessageContaining("Lease del refresco Apex perdido");
        repositorio.registrarFalla("la2", 420, tomadoB.plus(Duration.ofMinutes(1)), tomadoA);      // no hace nada

        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_snapshot", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM apex_entrada", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT refresco_tomado_en FROM apex_estado WHERE region_codigo = 'la2' "
                + "AND cola_id = 420", java.sql.Timestamp.class).toInstant()).isEqualTo(tomadoB);
        assertThat(repositorio.fallasConsecutivas("la2", 420)).isZero();
    }

    @Test
    void tomarRefrescoEsAtomicoYRespetaTtlLeaseYBackoff() {
        Duration ttl = Duration.ofHours(1);
        Duration lease = Duration.ofMinutes(5);

        assertThat(repositorio.tomarRefresco("la2", 420, AHORA, ttl, lease)).isTrue();
        assertThat(repositorio.tomarRefresco("la2", 420, AHORA.plusSeconds(60), ttl, lease)).isFalse();      // tomado
        assertThat(repositorio.tomarRefresco("la2", 420, AHORA.plus(Duration.ofMinutes(6)), ttl, lease)).isTrue();   // lease vencido

        publicarConLease("la2", 420, List.of(fila("a", 1)), AHORA);
        assertThat(repositorio.tomarRefresco("la2", 420, AHORA.plus(Duration.ofMinutes(59)), ttl, lease)).isFalse();    // reciente
        assertThat(repositorio.tomarRefresco("la2", 420, AHORA.plus(Duration.ofMinutes(61)), ttl, lease)).isTrue();     // vencido

        repositorio.registrarFalla("la2", 420, AHORA.plus(Duration.ofMinutes(100)), AHORA.plus(Duration.ofMinutes(61)));
        assertThat(repositorio.fallasConsecutivas("la2", 420)).isEqualTo(1);
        assertThat(repositorio.tomarRefresco("la2", 420, AHORA.plus(Duration.ofMinutes(90)), ttl, lease)).isFalse();    // en espera
        assertThat(repositorio.tomarRefresco("la2", 420, AHORA.plus(Duration.ofMinutes(101)), ttl, lease)).isTrue();
        assertThat(repositorio.estados("la2").get(ColaApex.SOLO).estado()).isEqualTo(EstadoApex.DISPONIBLE);   // lo publicado sigue
    }

    @Test
    void unRiotCaidoNoPublicaConservaElAnteriorYRegistraFalla() {
        publicarConLease("br1", 420, List.of(fila("viejo", 1)), AHORA.minus(Duration.ofHours(3)));
        riot.stubFor(get(urlEqualTo("/lol/league/v4/challengerleagues/by-queue/RANKED_SOLO_5x5"))
                .willReturn(aResponse().withStatus(503)));
        stubDeRiot("RANKED_FLEX_SR", liga("CHALLENGER", "x"), liga("GRANDMASTER", "x"), liga("MASTER", "x", PUUID_A));

        SnapshotApex snapshot = servicio().leer(Plataforma.BR1);

        // Solo/Duo no se pudo refrescar: sigue el anterior. Flex sí se publicó.
        assertThat(jugador(snapshot, "viejo").solo()).isNotNull();
        assertThat(jugador(snapshot, PUUID_A).solo()).isNull();
        assertThat(jdbc.queryForObject("SELECT fallas_consecutivas FROM apex_estado WHERE region_codigo = 'br1' AND cola_id = 420",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT fallas_consecutivas FROM apex_estado WHERE region_codigo = 'br1' AND cola_id = 440",
                Integer.class)).isZero();       // Flex salió bien: independiente de Solo/Duo
        assertThat(servicio().leer(Plataforma.BR1).flex().estado()).isEqualTo(EstadoApex.DISPONIBLE);
    }

    @Test
    void losLogsDeUnRefrescoConErrorYUnoExitosoNoLlevanLaClaveNiPuuids(CapturedOutput salida) {
        stubsCompletos();
        servicio().leer(Plataforma.LA2);       // exitoso
        riot.stubFor(get(urlEqualTo("/lol/league/v4/challengerleagues/by-queue/RANKED_SOLO_5x5"))
                .willReturn(aResponse().withStatus(500).withBody("{\"puuid\":\"" + PUUID_A + "\"}")));
        jdbc.update("UPDATE apex_estado SET actualizado_en = NULL, refresco_tomado_en = NULL, proximo_intento_en = NULL");
        servicio().leer(Plataforma.NA1);       // con error

        assertThat(salida.getAll()).contains("Snapshot Apex publicado").contains("Snapshot Apex sin refrescar")
                .doesNotContain(CLAVE).doesNotContain("puuid-secreto").doesNotContain(PUUID_A)
                .doesNotContain(PUUID_B).doesNotContain(PUUID_C);
    }
}
