package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.genlol.api.riot.PartidaRiot;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Mapeo de los datos de estilo de Match-v5 a los 7 rasgos v1 (KAN-28). */
class EstiloDeJuegoTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Participante de 30 min con los campos de estilo dados (JSON crudo, como llega de Riot). */
    private static PartidaRiot.Participante conEstilo(String extras) {
        return JSON.readValue("""
                {"puuid":"yo","teamId":100,"championId":1,"win":true,"gameEndedInEarlySurrender":false,"kills":1,"assists":1,"totalMinionsKilled":1,"neutralMinionsKilled":0,"goldEarned":1,"totalDamageDealtToChampions":1,"visionScore":1,"damageDealtToObjectives":1,"turretKills":0,"dragonKills":0,"baronKills":0,"timePlayed":1800,"deaths":6%s}""".formatted(extras),
                PartidaRiot.Participante.class);
    }

    private static final String COMPLETO = """
            ,"wardsPlaced":24,"wardsKilled":9,"detectorWardsPlaced":6,
            "challenges":{"laneMinionsFirst10Minutes":70,"jungleCsBefore10Minutes":8,"takedownsFirstXMinutes":3,
            "killParticipation":0.55,"killsNearEnemyTurret":2,"controlWardsPlaced":6,"wardTakedowns":10}""";

    @Test
    void mapeaCadaCampoASuRasgo() {
        EstiloDeJuego e = EstiloDeJuego.de(conEstilo(COMPLETO), false);

        assertThat(e.cs10()).isEqualTo(78);
        assertThat(e.presionTemprana()).isEqualTo(3);
        assertThat(e.visionColocada()).isCloseTo(1.0, within(1e-9));       // (24 + 6) / 30 min
        assertThat(e.visionNegada()).isCloseTo(0.3, within(1e-9));         // 9 / 30
        assertThat(e.participacionKills()).isEqualTo(0.55);
        assertThat(e.killsBajoTorre()).isCloseTo(2 / 30.0, within(1e-9));
        assertThat(e.muertes()).isCloseTo(0.2, within(1e-9));              // 6 / 30
    }

    @Test
    void unCampoSueltoAusenteDejaNuloSoloSuRasgo() {
        EstiloDeJuego e = EstiloDeJuego.de(conEstilo(COMPLETO.replace("\"jungleCsBefore10Minutes\":8,", "")
                .replace("\"wardsKilled\":9,", "")), false);

        assertThat(e.cs10()).isNull();          // le falta una de las dos partes
        assertThat(e.visionNegada()).isNull();
        assertThat(e.presionTemprana()).isEqualTo(3);
        assertThat(e.visionColocada()).isNotNull();
    }

    @Test
    void sinBloqueChallengesQuedanNulosLosRasgosQueDependenDeEl() {
        EstiloDeJuego e = EstiloDeJuego.de(conEstilo(",\"wardsPlaced\":24,\"wardsKilled\":9,\"detectorWardsPlaced\":6"), false);

        assertThat(e.cs10()).isNull();
        assertThat(e.presionTemprana()).isNull();
        assertThat(e.participacionKills()).isNull();
        assertThat(e.killsBajoTorre()).isNull();
        // Los que salen de campos base del Participante se calculan igual.
        assertThat(e.visionColocada()).isNotNull();
        assertThat(e.visionNegada()).isNotNull();
        assertThat(e.muertes()).isNotNull();

        assertThat(EstiloDeJuego.de(conEstilo(""), false))
                .isEqualTo(new EstiloDeJuego(null, null, null, null, null, null, 0.2));
    }

    @Test
    void ceroEsUnValorYNoSeConfundeConNulo() {
        EstiloDeJuego e = EstiloDeJuego.de(JSON.readValue("""
                {"puuid":"yo","teamId":100,"championId":1,"win":true,"gameEndedInEarlySurrender":false,"kills":1,"assists":1,"totalMinionsKilled":1,"neutralMinionsKilled":0,"goldEarned":1,"totalDamageDealtToChampions":1,"visionScore":1,"damageDealtToObjectives":1,"turretKills":0,"dragonKills":0,"baronKills":0,"timePlayed":1800,"deaths":0,
                "wardsPlaced":0,"wardsKilled":0,"detectorWardsPlaced":0,
                "challenges":{"laneMinionsFirst10Minutes":0,"jungleCsBefore10Minutes":0,"takedownsFirstXMinutes":0,
                "killParticipation":0,"killsNearEnemyTurret":0}}""", PartidaRiot.Participante.class), false);

        assertThat(e).isEqualTo(new EstiloDeJuego(0d, 0d, 0d, 0d, 0d, 0d, 0d));
    }

    @Test
    void valoresMalformadosNegativosOEnormesQuedanNulosSinRomperLaPartida() {
        EstiloDeJuego e = EstiloDeJuego.de(conEstilo("""
                ,"wardsPlaced":"muchos","wardsKilled":-3,"detectorWardsPlaced":6,
                "challenges":{"laneMinionsFirst10Minutes":1e308,"jungleCsBefore10Minutes":8,
                "takedownsFirstXMinutes":{"x":1},"killParticipation":1.7,"killsNearEnemyTurret":null,
                "campoNuevoDeRiot":"lo que sea"}"""), false);

        assertThat(e).isEqualTo(new EstiloDeJuego(null, null, null, null, null, null, 0.2));
        // Un bloque challenges que no es objeto tampoco rompe.
        assertThat(EstiloDeJuego.de(conEstilo(",\"challenges\":[1,2]"), false).cs10()).isNull();
    }

    @Test
    void unaParticipacionApenasMayorAUnoSeLlevaAUnoYUnaAbsurdaQuedaNula() {
        assertThat(EstiloDeJuego.de(conEstilo(COMPLETO.replace("0.55", "1.03")), false).participacionKills()).isEqualTo(1.0);
        assertThat(EstiloDeJuego.de(conEstilo(COMPLETO.replace("0.55", "1.2")), false).participacionKills()).isNull();
    }

    @Test
    void enRemakeTodoEsNuloYConTiempoJugadoCeroLosValoresPorMinuto() {
        assertThat(EstiloDeJuego.de(conEstilo(COMPLETO), true)).isEqualTo(EstiloDeJuego.VACIO);

        EstiloDeJuego cero = EstiloDeJuego.de(JSON.readValue("""
                {"puuid":"yo","teamId":100,"championId":1,"win":true,"gameEndedInEarlySurrender":false,"kills":1,"assists":1,"totalMinionsKilled":1,"neutralMinionsKilled":0,"goldEarned":1,"totalDamageDealtToChampions":1,"visionScore":1,"damageDealtToObjectives":1,"turretKills":0,"dragonKills":0,"baronKills":0,"timePlayed":0,"deaths":6%s}""".formatted(COMPLETO),
                PartidaRiot.Participante.class), false);
        assertThat(cero.muertes()).isNull();
        assertThat(cero.visionColocada()).isNull();
        assertThat(cero.cs10()).isEqualTo(78);   // no es por minuto
    }
}
