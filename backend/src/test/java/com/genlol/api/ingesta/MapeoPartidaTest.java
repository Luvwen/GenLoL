package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.PartidasDePrueba.EQUIPOS;
import static com.genlol.api.ingesta.PartidasDePrueba.diez;
import static com.genlol.api.ingesta.PartidasDePrueba.jsonCompleto;
import static com.genlol.api.ingesta.PartidasDePrueba.leer;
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

    // --- KAN-45: ítems, hechizos, runas, nivel y objetivos --------------------------------

    private static PartidaImportada completa(String equipamientoPrimero, String equipos) {
        return MapeoPartida.mapear("LA2_45", Plataforma.LA2, leer(jsonCompleto("LA2_45", "yo", equipamientoPrimero, equipos)))
                .orElseThrow();
    }

    private static Equipamiento delPrimero(String equipamiento) {
        return completa(equipamiento, EQUIPOS).jugadores().getFirst().equipamiento();
    }

    @Test
    void losItemsVanASuSlotYElCeroEsUnSlotVacio() {
        assertThat(completa(null, EQUIPOS).jugadores()).allSatisfy(j ->
                assertThat(j.equipamiento().items()).containsExactly(3006, 3031, null, 6672, null, null, 3340));
    }

    @Test
    void tomaLosDosHechizos() {
        assertThat(completa(null, EQUIPOS).jugadores().getFirst().equipamiento()).satisfies(e -> {
            assertThat(e.hechizo1()).isEqualTo(4);
            assertThat(e.hechizo2()).isEqualTo(14);
        });
    }

    @Test
    void tomaLaRunaPrincipalYElEstiloSecundario() {
        assertThat(completa(null, EQUIPOS).jugadores().getFirst().equipamiento()).satisfies(e -> {
            assertThat(e.runaPrincipal()).isEqualTo(8005);
            assertThat(e.estiloSecundario()).isEqualTo(8100);
        });
    }

    @Test
    void tomaLaPaginaDeRunasCompletaConLosFragmentosEnSuOrden() {
        assertThat(completa(null, EQUIPOS).jugadores().getFirst().equipamiento().runas())
                .isEqualTo(new Runas(8000, List.of(8005, 9111), List.of(8139), List.of(5005, 5008, 5001)));
        assertThat(completa(null, EQUIPOS).ordenes()).isEmpty();          // el orden no viene en el detalle
    }

    @Test
    void unaRunaInvalidaAnulaSoloSuLista() {
        Runas r = delPrimero("\"perks\":{\"statPerks\":{\"offense\":5005,\"flex\":-1,\"defense\":5001},\"styles\":["
                + "{\"description\":\"primaryStyle\",\"style\":8000,\"selections\":[{\"perk\":8005},{\"perk\":\"x\"}]},"
                + "{\"description\":\"subStyle\",\"style\":8100,\"selections\":[{\"perk\":8139}]}]}").runas();

        assertThat(r).isEqualTo(new Runas(8000, null, List.of(8139), null));
    }

    @Test
    void tomaElNivelDeCampeonYLosObjetivosDeCadaEquipo() {
        PartidaImportada p = completa(null, EQUIPOS);

        assertThat(p.jugadores()).allSatisfy(j -> assertThat(j.equipamiento().nivelCampeon()).isEqualTo(16));
        assertThat(p.equipos()).containsExactly(
                new ObjetivosEquipo((short) 100, 8, 1, 3, 1, 1),
                new ObjetivosEquipo((short) 200, 3, 0, 1, 0, 0));
    }

    @Test
    void unJsonViejoSinLosCamposNuevosQuedaConNulosSinFallar() {
        PartidaImportada p = MapeoPartida.mapear("LA2_46", Plataforma.LA2, leer(PartidasDePrueba.json("LA2_46", "yo", 420, 10)))
                .orElseThrow();

        assertThat(p.jugadores()).hasSize(10).allSatisfy(j -> assertThat(j.equipamiento()).isEqualTo(Equipamiento.VACIO));
        assertThat(p.equipos()).isEmpty();
    }

    @Test
    void unItemOHechizoFueraDeRangoONoEnteroQuedaVacioSinRechazarLaPartida() {
        Equipamiento e = delPrimero("\"item0\":100000,\"item1\":-1,\"item2\":\"3006\",\"item3\":1.5,\"item4\":null,"
                + "\"item5\":{},\"item6\":3340,\"summoner1Id\":99999999999,\"summoner2Id\":\"x\",\"champLevel\":31");

        assertThat(e.items()).containsExactly(null, null, null, null, null, null, 3340);
        assertThat(e.hechizo1()).isNull();
        assertThat(e.hechizo2()).isNull();
        assertThat(e.nivelCampeon()).isNull();
    }

    @Test
    void unaPartidaSinPerksOConPerksRarosSeGuardaSinRunas() {
        assertThat(delPrimero("")).satisfies(e -> {          // remake: Riot no manda perks
            assertThat(e.runaPrincipal()).isNull();
            assertThat(e.estiloSecundario()).isNull();
        });
        assertThat(delPrimero("\"perks\":{\"styles\":\"no-es-lista\"}").runaPrincipal()).isNull();
        assertThat(delPrimero("\"perks\":{\"styles\":[{},{},{},{},{}]}").estiloSecundario()).isNull();   // más de 4 estilos
        assertThat(delPrimero("\"perks\":{\"styles\":[{\"style\":8000,\"selections\":"
                + "[{\"perk\":1},{},{},{},{},{},{}]},{\"style\":8100}]}")).satisfies(e -> {          // más de 6 selecciones
            assertThat(e.runaPrincipal()).isNull();
            assertThat(e.estiloSecundario()).isEqualTo(8100);
        });
    }

    @Test
    void losEstilosSeEligenPorSuDescripcionAunqueRiotCambieElOrden() {
        assertThat(delPrimero("\"perks\":{\"styles\":[{\"description\":\"subStyle\",\"style\":8100,"
                + "\"selections\":[{\"perk\":8139}]},{\"description\":\"primaryStyle\",\"style\":8000,"
                + "\"selections\":[{\"perk\":8005}]}]}")).satisfies(e -> {
            assertThat(e.runaPrincipal()).isEqualTo(8005);
            assertThat(e.estiloSecundario()).isEqualTo(8100);
        });
    }

    @Test
    void losEquiposInvalidosORepetidosSeOmitenYUnConteoRaroQuedaNulo() {
        PartidaImportada p = completa(null, "[{\"teamId\":100,\"objectives\":{\"tower\":{\"kills\":-1},"
                + "\"dragon\":{\"kills\":\"2\"},\"baron\":{\"kills\":2}}},{\"teamId\":100},{\"teamId\":0},"
                + "{\"teamId\":\"200\"},{\"teamId\":200,\"objectives\":\"x\"}]");

        assertThat(p.equipos()).containsExactly(
                new ObjetivosEquipo((short) 100, null, null, null, null, 2),
                new ObjetivosEquipo((short) 200, null, null, null, null, null));
        assertThat(completa(null, "{\"teamId\":100}").equipos()).isEmpty();      // no es lista
    }

    @Test
    void mapeaDanoRecibidoCentinelasYNivelDeInvocador() {
        // KAN-79: el control wards es detectorWardsPlaced; el nivel sale de summonerLevel (100 en el primero).
        assertThat(completa(null, EQUIPOS).jugadores().getFirst().equipos())
                .isEqualTo(new DatosEquipos(15000, (short) 12, (short) 3, (short) 2, (short) 100));
    }

    @Test
    void unDatoDeEquiposInvalidoOFaltanteQuedaNuloSinRechazarLaPartida() {
        PartidaImportada raro = completa("\"totalDamageTaken\":-5,\"wardsPlaced\":\"12\",\"wardsKilled\":99999,"
                + "\"detectorWardsPlaced\":1.5", EQUIPOS);
        assertThat(raro.jugadores().getFirst().equipos())
                .isEqualTo(new DatosEquipos(null, null, null, null, (short) 100));
        // Partida vieja (sin los campos): todo nulo salvo lo que ya traía.
        assertThat(completa("", EQUIPOS).jugadores().getFirst().equipos())
                .isEqualTo(new DatosEquipos(null, null, null, null, (short) 100));
    }
}
