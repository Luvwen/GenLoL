package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.genlol.api.ingesta.OrdenDeBuild.EventoItem;

import org.junit.jupiter.api.Test;

/** De la cronología de Riot al orden de compra y de habilidades (KAN-69), sin base ni red. */
class OrdenDeBuildTest {

    private static final String ID = "LA2_69";

    /** Orden del primer jugador con esos eventos. */
    private static OrdenDeBuild orden(String... eventos) {
        return ordenes(eventos).get("yo");
    }

    private static Map<String, OrdenDeBuild> ordenes(String... eventos) {
        return OrdenDeBuild.de(ID, PartidasDePrueba.leerCronologia(
                PartidasDePrueba.cronologia(ID, "yo", String.join(",", eventos))));
    }

    private static String item(String tipo, int milisegundos, int item) {
        return "{\"type\":\"" + tipo + "\",\"timestamp\":" + milisegundos + ",\"participantId\":1,\"itemId\":" + item + "}";
    }

    private static String deshacer(Object antes, Object despues) {
        return "{\"type\":\"ITEM_UNDO\",\"timestamp\":9000,\"participantId\":1,\"beforeId\":" + antes + ",\"afterId\":"
                + despues + "}";
    }

    private static String subir(Object habilidad, String tipo) {
        return "{\"type\":\"SKILL_LEVEL_UP\",\"timestamp\":1000,\"participantId\":1,\"skillSlot\":" + habilidad
                + ",\"levelUpType\":\"" + tipo + "\"}";
    }

    @Test
    void cadaJugadorRecibeSusComprasVentasYHabilidadesEnOrdenPorPuuid() {
        Map<String, OrdenDeBuild> ordenes = ordenes(PartidasDePrueba.EVENTOS);

        assertThat(ordenes).hasSize(10);
        assertThat(ordenes.get("yo")).isEqualTo(new OrdenDeBuild(
                List.of(new EventoItem(5, 1055, false), new EventoItem(6, 2003, false), new EventoItem(600, 2003, true)),
                List.of(1, 2)));
        // Sin eventos propios: listas vacías, no nulas (la cronología existe).
        assertThat(ordenes.get("la2-69-j5")).isEqualTo(new OrdenDeBuild(List.of(), List.of()));
    }

    @Test
    void deshacerUnaCompraQuitaSoloLaUltimaDeEseItem() {
        OrdenDeBuild o = orden(item("ITEM_PURCHASED", 1000, 2003), item("ITEM_PURCHASED", 2000, 1055),
                item("ITEM_PURCHASED", 3000, 2003), deshacer(2003, 0));

        assertThat(o.compras()).containsExactly(new EventoItem(1, 2003, false), new EventoItem(2, 1055, false));
    }

    @Test
    void deshacerUnaVentaQuitaLaVentaYDejaLaCompra() {
        OrdenDeBuild o = orden(item("ITEM_PURCHASED", 1000, 1055), item("ITEM_SOLD", 2000, 1055), deshacer(0, 1055));

        assertThat(o.compras()).containsExactly(new EventoItem(1, 1055, false));
    }

    @Test
    void siRiotNoDiceQueSeDeshizoSeQuitaElUltimoMovimiento() {
        // Secuencia real: cambia la baratija y deshace eso, un ítem que Riot no nombra y dos libros.
        OrdenDeBuild o = orden(item("ITEM_PURCHASED", 1000, 3916), item("ITEM_PURCHASED", 2000, 1052),
                item("ITEM_PURCHASED", 2100, 1052), item("ITEM_PURCHASED", 3000, 2055),
                item("ITEM_PURCHASED", 4000, 3363), deshacer(0, 3363), deshacer(0, 0), deshacer(1052, 0), deshacer(1052, 0));

        assertThat(o.compras()).containsExactly(new EventoItem(1, 3916, false));
        assertThat(orden(deshacer(0, 0)).compras()).isEmpty();
    }

    @Test
    void siNoSeEntiendeQueSeDeshizoElOrdenQuedaNulo() {
        assertThat(orden(item("ITEM_PURCHASED", 1000, 1055), deshacer("\"x\"", "null")).compras()).isNull();
    }

    @Test
    void lasEvolucionesNoCuentanComoSubidas() {
        assertThat(orden(subir(1, "NORMAL"), subir(4, "NORMAL"), subir(1, "EVOLVE"), subir(3, "NORMAL")).habilidades())
                .containsExactly(1, 4, 3);
    }

    @Test
    void unaHabilidadInvalidaAnulaLasHabilidadesPeroNoLasCompras() {
        for (Object mala : new Object[] {0, 5, "\"1\"", "null", 1.5}) {
            OrdenDeBuild o = orden(item("ITEM_PURCHASED", 1000, 1055), subir(1, "NORMAL"), subir(mala, "NORMAL"));
            assertThat(o.habilidades()).as("habilidad %s", mala).isNull();
            assertThat(o.compras()).hasSize(1);
        }
    }

    @Test
    void unaCompraInvalidaAnulaSoloLasComprasDeEseJugador() {
        String delSegundo = item("ITEM_PURCHASED", 1000, 1001).replace("\"participantId\":1", "\"participantId\":2");
        for (String mala : List.of(item("ITEM_PURCHASED", -1, 1055), item("ITEM_PURCHASED", 1000, 0),
                item("ITEM_SOLD", 1000, 1_000_000),
                "{\"type\":\"ITEM_PURCHASED\",\"timestamp\":\"ya\",\"participantId\":1,\"itemId\":1055}")) {
            Map<String, OrdenDeBuild> ordenes = ordenes(mala, subir(2, "NORMAL"), delSegundo);
            assertThat(ordenes.get("yo").compras()).as(mala).isNull();
            assertThat(ordenes.get("yo").habilidades()).containsExactly(2);
            assertThat(ordenes.get("la2-69-j1").compras()).containsExactly(new EventoItem(1, 1001, false));
        }
    }

    @Test
    void masEventosQueElTopeDejanLaListaNula() {
        String compra = item("ITEM_PURCHASED", 1000, 2003);
        assertThat(orden(Collections.nCopies(300, compra).toArray(String[]::new)).compras()).hasSize(300);
        assertThat(orden(Collections.nCopies(301, compra).toArray(String[]::new)).compras()).isNull();
        String subida = subir(1, "NORMAL");
        assertThat(orden(Collections.nCopies(30, subida).toArray(String[]::new)).habilidades()).hasSize(30);
        assertThat(orden(Collections.nCopies(31, subida).toArray(String[]::new)).habilidades()).isNull();
    }

    @Test
    void eventosDeNadieODeUnTipoDesconocidoSeIgnoran() {
        String deNadie = item("ITEM_PURCHASED", 1000, 1055).replace("\"participantId\":1", "\"participantId\":0");
        OrdenDeBuild o = orden(item("ITEM_DESTROYED", 1000, 1055), deNadie, "null", "{}", "{\"type\":7,\"participantId\":1}");

        assertThat(o).isEqualTo(new OrdenDeBuild(List.of(), List.of()));
    }

    @Test
    void unaCronologiaQueNoSirveNoDaNingunOrden() {
        String buena = PartidasDePrueba.cronologia(ID, "yo", PartidasDePrueba.EVENTOS);
        String repetido = buena.replace("\"participantId\":2,\"puuid\"", "\"participantId\":1,\"puuid\"");

        assertThat(OrdenDeBuild.de(ID, null)).isEmpty();
        assertThat(OrdenDeBuild.de(ID, PartidasDePrueba.leerCronologia("{}"))).isEmpty();
        assertThat(OrdenDeBuild.de("LA2_70", PartidasDePrueba.leerCronologia(buena))).isEmpty();     // otra Partida
        assertThat(OrdenDeBuild.de(ID, PartidasDePrueba.leerCronologia(repetido))).isEmpty();
        assertThat(OrdenDeBuild.de(ID, PartidasDePrueba.leerCronologia(buena.replace("\"frames\"", "\"otra\"")))).isEmpty();
    }
}
