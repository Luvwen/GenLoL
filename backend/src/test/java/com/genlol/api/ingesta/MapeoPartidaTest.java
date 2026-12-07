package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.PartidasDePrueba.diez;
import static com.genlol.api.ingesta.PartidasDePrueba.participante;
import static com.genlol.api.ingesta.PartidasDePrueba.partida;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;

import org.junit.jupiter.api.Test;

class MapeoPartidaTest {

    @Test
    void traduceLaPartidaAlModelo() {
        PartidaImportada p = MapeoPartida.mapear("LA2_1", Plataforma.LA2, partida("LA2_1", 420, 1800, diez("yo", "LA2_1")))
                .orElseThrow();

        assertThat(p.regionCodigo()).isEqualTo("la2");
        assertThat(p.colaId()).isEqualTo(420);
        assertThat(p.duracionSegundos()).isEqualTo(1800);
        assertThat(p.esRemake()).isFalse();
        assertThat(p.jugadores()).hasSize(10);
        assertThat(p.jugadores().getFirst()).satisfies(j -> {
            assertThat(j.puuid()).isEqualTo("yo");
            assertThat(j.rol()).isEqualTo("TOP");
            assertThat(j.cs()).isEqualTo(180);          // súbditos + monstruos
            assertThat(j.abandono()).isFalse();
            assertThat(j.segundoSalida()).isNull();
        });
    }

    @Test
    void quienJugoMenosDelSetentaYCincoPorCientoEsAbandono() {
        List<PartidaRiot.Participante> jugadores = new ArrayList<>(diez("yo", "LA2_2"));
        jugadores.set(1, participante("se-fue", 100, "JUNGLE", 1349, false));    // 74,9 % de 1800
        jugadores.set(2, participante("se-quedo", 100, "MIDDLE", 1350, false));  // 75 %

        PartidaImportada p = MapeoPartida.mapear("LA2_2", Plataforma.LA2, partida("LA2_2", 420, 1800, jugadores)).orElseThrow();

        assertThat(p.jugadores().get(1).abandono()).isTrue();
        assertThat(p.jugadores().get(1).segundoSalida()).isEqualTo(1349);
        assertThat(p.jugadores().get(2).abandono()).isFalse();
    }

    @Test
    void unRemakeNoTieneAbandonos() {
        List<PartidaRiot.Participante> jugadores = new ArrayList<>(diez("yo", "LA2_3"));
        jugadores.set(1, participante("afk", 100, "JUNGLE", 10, true));

        PartidaImportada p = MapeoPartida.mapear("LA2_3", Plataforma.LA2, partida("LA2_3", 420, 200, jugadores)).orElseThrow();

        assertThat(p.esRemake()).isTrue();
        assertThat(p.jugadores()).noneMatch(PartidaImportada.Jugador::abandono);
    }

    @Test
    void unRolDesconocidoQuedaVacioYLosBotsSeOmiten() {
        List<PartidaRiot.Participante> jugadores = List.of(
                participante("yo", 100, "", 1200, false),
                participante("BOT", 200, "TOP", 1200, false),
                participante("BOT", 200, "MIDDLE", 1200, false));

        PartidaImportada p = MapeoPartida.mapear("LA2_4", Plataforma.LA2, partida("LA2_4", 830, 1200, jugadores)).orElseThrow();

        assertThat(p.jugadores()).singleElement().satisfies(j -> assertThat(j.rol()).isNull());
    }

    @Test
    void descartaDatosQueNoCierran() {
        var buena = partida("LA2_5", 420, 1800, diez("yo", "LA2_5"));
        List<PartidaRiot.Participante> repetidos = new ArrayList<>(diez("yo", "LA2_5"));
        repetidos.set(1, participante("yo", 200, "TOP", 1800, false));

        assertThat(MapeoPartida.mapear("LA2_OTRA", Plataforma.LA2, buena)).isEmpty();          // id distinto al pedido
        assertThat(MapeoPartida.mapear("LA2_5", Plataforma.LA2, partida("LA2_5", 420, 1800, repetidos))).isEmpty();
        assertThat(MapeoPartida.mapear("LA2_5", Plataforma.LA2,
                partida("LA2_5", 420, 1800, List.of(participante("../x", 100, "TOP", 1800, false))))).isEmpty();
        assertThat(MapeoPartida.mapear("LA2_5", Plataforma.LA2, new PartidaRiot(buena.metadata(), null))).isEmpty();
        assertThat(MapeoPartida.mapear("LA2_5", Plataforma.LA2, null)).isEmpty();
    }

    @Test
    void descartaValoresFueraDeRangoEnLugarDeTruncarlos() {
        assertThat(conPrimerJugador(new PartidaRiot.Participante("yo", "N", "T", 100, "TOP", 64, true, false, 1800,
                65541, 1, 1, 10, 10, 1, 1, 1, 1, 0, 0, 0))).isEmpty();          // kills: 65541 truncado daría 5
        assertThat(conPrimerJugador(new PartidaRiot.Participante("yo", "N", "T", 100, "TOP", 64, true, false, 1800,
                1, 1, 1, Integer.MAX_VALUE, 1, 1, 1, 1, 1, 0, 0, 0))).isEmpty(); // CS: la suma desborda
        assertThat(conPrimerJugador(new PartidaRiot.Participante("yo", "N", "T", 100, "TOP", 64, true, false, 1800,
                1, 1, 1, 10, 10, -5, 1, 1, 1, 0, 0, 0))).isEmpty();              // oro negativo
        assertThat(conPrimerJugador(new PartidaRiot.Participante("yo", "N", "T", 100, "TOP", 0, true, false, 1800,
                1, 1, 1, 10, 10, 1, 1, 1, 1, 0, 0, 0))).isEmpty();               // sin campeón
        assertThat(conPrimerJugador(new PartidaRiot.Participante("yo", "N", "T", 0, "TOP", 64, true, false, 1800,
                1, 1, 1, 10, 10, 1, 1, 1, 1, 0, 0, 0))).isEmpty();               // sin equipo
    }

    private static java.util.Optional<PartidaImportada> conPrimerJugador(PartidaRiot.Participante p) {
        List<PartidaRiot.Participante> jugadores = new ArrayList<>(diez("yo", "LA2_6"));
        jugadores.set(0, p);
        return MapeoPartida.mapear("LA2_6", Plataforma.LA2, partida("LA2_6", 420, 1800, jugadores));
    }

    @Test
    void lasPendientesSonLasNoGuardadasEnElMismoOrden() {
        assertThat(MapeoPartida.pendientes(List.of("LA2_9", "LA2_8", "LA2_7", "LA2_8", "LA2_6"), Set.of("LA2_8")))
                .containsExactly("LA2_9", "LA2_7", "LA2_6");
    }

    @Test
    void tomaElIconoYElNivelYDescartaLosFueraDeRangoSinInvalidarLaPartida() {
        PartidaRiot.Participante base = participante("yo", 100, "TOP", 1800, false);

        assertThat(conPrimerJugador(conIcono(base, 4568, 312)).orElseThrow().jugadores().getFirst())
                .satisfies(j -> {
                    assertThat(j.iconoId()).isEqualTo(4568);
                    assertThat(j.nivel()).isEqualTo(312);
                });
        assertThat(conPrimerJugador(conIcono(base, -1, 0)).orElseThrow().jugadores().getFirst())
                .satisfies(j -> {
                    assertThat(j.iconoId()).isNull();
                    assertThat(j.nivel()).isNull();
                });
        assertThat(conPrimerJugador(conIcono(base, null, null)).orElseThrow().jugadores().getFirst().iconoId()).isNull();
    }

    private static PartidaRiot.Participante conIcono(PartidaRiot.Participante p, Integer icono, Integer nivel) {
        return new PartidaRiot.Participante(p.puuid(), p.riotIdGameName(), p.riotIdTagline(), p.teamId(), p.teamPosition(),
                p.championId(), p.win(), p.gameEndedInEarlySurrender(), p.timePlayed(), p.kills(), p.deaths(), p.assists(),
                p.totalMinionsKilled(), p.neutralMinionsKilled(), p.goldEarned(), p.totalDamageDealtToChampions(),
                p.visionScore(), p.damageDealtToObjectives(), p.turretKills(), p.dragonKills(), p.baronKills(),
                null, null, null, null, icono, nivel);
    }
}
