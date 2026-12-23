package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Los ítems iniciales, el core y las opciones (KAN-108). Completos: del 101 al 109. */
class AcumuladorItemsTest {

    private static final CatalogoItems CATALOGO = new CatalogoItems(
            Set.of(101, 102, 103, 104, 105, 106, 107, 108, 109));

    private static FilaCampeon.Evento compra(int segundo, int item) {
        return new FilaCampeon.Evento(segundo, item, false);
    }

    private static FilaCampeon.Evento venta(int segundo, int item) {
        return new FilaCampeon.Evento(segundo, item, true);
    }

    private static FilaCampeon fila(boolean gano, List<FilaCampeon.Evento> eventos) {
        return new FilaCampeon(gano, null, null, null, null, null, null, null, null, eventos);
    }

    /** Una Partida que compra esos ítems, uno por minuto desde el minuto 5. */
    private static FilaCampeon comprando(boolean gano, int... items) {
        List<FilaCampeon.Evento> eventos = new ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            eventos.add(compra(300 + 60 * i, items[i]));
        }
        return fila(gano, eventos);
    }

    private static Estadisticas.Items items(CatalogoItems catalogo, FilaCampeon... filas) {
        var acumulador = new AcumuladorItems(catalogo);
        for (FilaCampeon fila : filas) {
            acumulador.agregar(fila);
        }
        return acumulador.resultado();
    }

    private static List<Integer> ids(Estadisticas.OpcionesDePosicion posicion) {
        return posicion.items().stream().map(Estadisticas.OpcionItem::item).toList();
    }

    @Test
    void losInicialesConservanRepetidosVanPorIdYNoLlevanBaratijas() {
        var iniciales = items(CATALOGO, fila(true, List.of(compra(3, 2003), compra(3, 1055), compra(4, 2003),
                compra(5, 3340), compra(6, 3363), compra(7, 3364)))).iniciales();

        assertThat(iniciales).isEqualTo(new Estadisticas.ConjuntoItems(1, 1, new BigDecimal("100.0"), 1,
                List.of(1055, 2003, 2003)));
    }

    @Test
    void unaVentaHastaElSegundo90SacaUnaCompraYDespuesNoImporta() {
        assertThat(items(CATALOGO, fila(true, List.of(compra(5, 1055), compra(5, 2003), compra(5, 2003),
                venta(90, 2003)))).iniciales().items()).containsExactly(1055, 2003);
        assertThat(items(CATALOGO, fila(true, List.of(compra(5, 1055), venta(91, 1055)))).iniciales().items())
                .containsExactly(1055);
        assertThat(items(CATALOGO, fila(true, List.of(compra(90, 1055), compra(91, 1054)))).iniciales().items())
                .containsExactly(1055);
        // Los eventos se ordenan por segundo antes de aplicarlos.
        assertThat(items(CATALOGO, fila(true, List.of(venta(40, 1055), compra(10, 1055), compra(20, 1054))))
                .iniciales().items()).containsExactly(1054);
    }

    @Test
    void sinNadaEnLosInicialesLaPartidaNoCuentaAhi() {
        var vacio = new Estadisticas.ConjuntoItems(0, 0, null, 0, null);
        assertThat(items(CATALOGO, fila(true, null), fila(true, List.of()), fila(true, List.of(compra(3, 3340))),
                fila(true, List.of(compra(10, 1055), venta(20, 1055))), fila(true, List.of(compra(91, 1055))))
                .iniciales()).isEqualTo(vacio);
    }

    @Test
    void elCoreSonLosTresPrimerosCompletosEnOrdenDeCompra() {
        var resultado = items(CATALOGO, comprando(true, 1001, 103, 2003, 101, 102, 104),
                comprando(false, 103, 101, 102), comprando(true, 101, 102, 103), comprando(true, 103, 101));

        // 103-101-102 y 101-102-103 son cores distintos.
        assertThat(resultado.core()).isEqualTo(new Estadisticas.ConjuntoItems(2, 1, new BigDecimal("50.0"), 3,
                List.of(103, 101, 102)));
        assertThat(resultado.completosDisponibles()).isTrue();
    }

    @Test
    void lasOpcionesSonLasTresMasJugadasPorPosicionSinLosDelCoreConDesempate() {
        List<FilaCampeon> filas = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            filas.add(comprando(true, 101, 102, 103));
        }
        filas.add(comprando(true, 101, 102, 103, 109));
        filas.add(comprando(false, 101, 102, 103, 109, 104));
        filas.add(comprando(true, 101, 102, 103, 108));       // empata en cantidad con 107: gana por victorias
        filas.add(comprando(false, 101, 102, 103, 107));
        filas.add(comprando(false, 101, 102, 103, 106));      // empata con 107: va el id menor
        // Otro core: su cuarto ítem es del core mostrado, así que cuenta como llegada pero no se ofrece.
        filas.add(comprando(true, 104, 105, 106, 101, 107, 108));

        var opciones = items(CATALOGO, filas.toArray(FilaCampeon[]::new)).opciones();

        assertThat(opciones).extracting(Estadisticas.OpcionesDePosicion::posicion).containsExactly(4, 5, 6);
        assertThat(opciones).extracting(Estadisticas.OpcionesDePosicion::partidasConDato).containsExactly(6, 2, 1);
        assertThat(ids(opciones.get(0))).containsExactly(109, 108, 106);
        assertThat(opciones.get(0).items().getFirst())
                .isEqualTo(new Estadisticas.OpcionItem(109, 2, 1, new BigDecimal("50.0")));
        assertThat(ids(opciones.get(1))).containsExactly(107, 104);
        assertThat(ids(opciones.get(2))).containsExactly(108);
    }

    @Test
    void unCompletoCuentaUnaVezEnSuPrimeraCompraAunqueSeVendaOSeRecompre() {
        var resultado = items(CATALOGO, fila(true, List.of(compra(300, 101), venta(400, 101), compra(500, 102),
                compra(600, 101), compra(700, 103), compra(800, 102), compra(900, 104))));

        assertThat(resultado.core().items()).containsExactly(101, 102, 103);
        assertThat(ids(resultado.opciones().get(0))).containsExactly(104);
        assertThat(resultado.opciones().get(1).partidasConDato()).isZero();
    }

    @Test
    void unItemFueraDelCatalogoSeSalteaYCorreLasPosiciones() {
        var resultado = items(CATALOGO, comprando(true, 101, 999999, 102, 103, 104));

        assertThat(resultado.core().items()).containsExactly(101, 102, 103);
        assertThat(ids(resultado.opciones().get(0))).containsExactly(104);
    }

    @Test
    void sinCatalogoSoloSalenLosInicialesYSinPartidasElCoreYLasPosicionesVanVacios() {
        var sinCatalogo = items(null, fila(true, List.of(compra(3, 1055))), comprando(true, 101, 102, 103));
        assertThat(sinCatalogo.completosDisponibles()).isFalse();
        assertThat(sinCatalogo.core()).isNull();
        assertThat(sinCatalogo.opciones()).isNull();
        assertThat(sinCatalogo.iniciales().items()).containsExactly(1055);

        var sinPartidas = items(CATALOGO);
        var vacio = new Estadisticas.ConjuntoItems(0, 0, null, 0, null);
        assertThat(sinPartidas.completosDisponibles()).isTrue();
        assertThat(sinPartidas.iniciales()).isEqualTo(vacio);
        assertThat(sinPartidas.core()).isEqualTo(vacio);
        assertThat(sinPartidas.opciones()).containsExactly(
                new Estadisticas.OpcionesDePosicion(4, 0, List.of()),
                new Estadisticas.OpcionesDePosicion(5, 0, List.of()),
                new Estadisticas.OpcionesDePosicion(6, 0, List.of()));
    }
}
