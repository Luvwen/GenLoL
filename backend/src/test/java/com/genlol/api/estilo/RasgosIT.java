package com.genlol.api.estilo;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Medias por personaje y Rol y clasificación de los rasgos de punta a punta (KAN-29). Cada test usa
 * sus propios ids de campeón: comparten la base.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class RasgosIT {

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
}
