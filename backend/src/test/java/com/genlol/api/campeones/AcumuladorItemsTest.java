package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Los ítems iniciales, el core y las opciones (KAN-108). Completos: del 101 al 109. */
class AcumuladorItemsTest {

    /**
     * 101 = 11 (1, 1) + 2; 102 = 11 (1, 1) + 1; 103 = 3. Los demás, sin receta.
     */
    private static final Map<Integer, List<Integer>> FROM = Map.of(101, List.of(11, 2), 102, List.of(11, 1),
            103, List.of(3), 11, List.of(1, 1));

    private static final CatalogoItems CATALOGO = new CatalogoItems(
            Set.of(101, 102, 103, 104, 105, 106, 107, 108, 109),
            Recetas.de(FROM.keySet(), FROM));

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

    private static List<List<Integer>> cores(Estadisticas.Items items) {
        return items.cores().opciones().stream().map(Estadisticas.OpcionCore::items).toList();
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
        assertThat(resultado.cores()).isEqualTo(new Estadisticas.Cores(3, List.of(
                new Estadisticas.OpcionCore(List.of(103, 101, 102), 2, 1, new BigDecimal("50.0")),
                new Estadisticas.OpcionCore(List.of(101, 102, 103), 1, 1, new BigDecimal("100.0")))));
        assertThat(resultado.completosDisponibles()).isTrue();
    }

    @Test
    void sonLosTresCoresMasJugadosConDesempateTambienEnElCorte() {
        var resultado = items(CATALOGO,
                comprando(true, 104, 105, 106),                                       // 1 partida: 5.º
                comprando(false, 103, 102, 101), comprando(true, 103, 102, 101),      // 2 y 1 victoria: ids mayores
                comprando(true, 101, 103, 102), comprando(false, 101, 103, 102),      // 2 y 1 victoria: ids menores
                comprando(true, 107, 108, 109), comprando(true, 107, 108, 109),       // 2 y 2 victorias
                comprando(false, 102, 101, 103), comprando(false, 102, 101, 103), comprando(false, 102, 101, 103));

        assertThat(cores(resultado)).containsExactly(List.of(102, 101, 103), List.of(107, 108, 109),
                List.of(101, 103, 102));
        // El total cuenta también los cores que no se muestran.
        assertThat(resultado.cores().partidasConDato()).isEqualTo(10);
        assertThat(resultado.cores().opciones().getFirst().winrate()).isEqualByComparingTo("0");
    }

    @Test
    void unaPartidaSinCronologiaOConMenosDeTresCompletosNoCuentaEnLosCores() {
        var resultado = items(CATALOGO, fila(true, null), comprando(true, 101, 102), comprando(true, 101, 102, 999999),
                comprando(false, 101, 102, 103));

        assertThat(resultado.cores()).isEqualTo(new Estadisticas.Cores(1,
                List.of(new Estadisticas.OpcionCore(List.of(101, 102, 103), 1, 0, new BigDecimal("0.0")))));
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
        // Otro core: su cuarto ítem es del core más jugado, así que cuenta como llegada pero no se ofrece. Los suyos
        // sí se ofrecen (106 y 104), aunque ese core también se muestre.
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

        assertThat(cores(resultado)).containsExactly(List.of(101, 102, 103));
        assertThat(ids(resultado.opciones().get(0))).containsExactly(104);
        assertThat(resultado.opciones().get(1).partidasConDato()).isZero();
    }

    @Test
    void unItemFueraDelCatalogoSeSalteaYCorreLasPosiciones() {
        var resultado = items(CATALOGO, comprando(true, 101, 999999, 102, 103, 104));

        assertThat(cores(resultado)).containsExactly(List.of(101, 102, 103));
        assertThat(ids(resultado.opciones().get(0))).containsExactly(104);
    }

    private static Estadisticas.Camino camino(int item, FilaCampeon... filas) {
        return items(CATALOGO, filas).caminos().stream().filter(c -> c.item() == item).findFirst().orElseThrow();
    }

    /** El camino de cada ítem con receta, en una sola Partida que compra esos ítems (negativo = venta). */
    private static List<List<Integer>> caminos(int... items) {
        List<FilaCampeon.Evento> eventos = new ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            eventos.add(new FilaCampeon.Evento(300 + i, Math.abs(items[i]), items[i] < 0));
        }
        return items(CATALOGO, fila(true, eventos)).caminos().stream().map(Estadisticas.Camino::componentes).toList();
    }

    @Test
    void elCaminoVaEnOrdenDeCompraConRepetidosSinVendidosNiLosDeOtroItem() {
        // Directos e indirectos; el 7 no es de ninguna receta.
        assertThat(caminos(1, 7, 2, 1, 11, 101, 3, 103, 102)).containsExactly(List.of(1, 2, 1, 11), List.of(3), List.of());
        // Lo vendido no cuenta; con dos copias queda una.
        assertThat(caminos(2, 1, 1, -1, -2, 101, 102, 103)).containsExactly(List.of(1), List.of(), List.of());
        // El componente que comparten 101 y 102 es del primero que se completa; la segunda copia, del otro.
        assertThat(caminos(11, 11, 101, 102, 103)).containsExactly(List.of(11), List.of(11), List.of());
        // Comprado el 11 entero, un 1 posterior ya no es suyo: queda para el 102.
        assertThat(caminos(11, 1, 101, 102, 103)).containsExactly(List.of(11), List.of(1), List.of());
        // El 1 suelto que también pide el 102: antes del 11 es parte de él, después es el directo.
        assertThat(caminos(1, 11, 1, 102, 101, 103)).containsExactly(List.of(1, 11, 1), List.of(), List.of());
        // Lo comprado después de la primera compra del ítem no es de su camino: lo usa la recompra.
        assertThat(caminos(101, 11, 2, 1, -101, 101, 103, 102)).containsExactly(List.of(), List.of(), List.of(1));
        // Vender un intermedio se lleva las partes con las que se armó.
        assertThat(caminos(1, 1, 11, -11, 2, 101, 102, 103)).containsExactly(List.of(2), List.of(), List.of());
    }

    /** Como el Eco de Luden: 21 y 22 llevan el 1, así que una copia suelta no dice de cuál de los dos es. */
    @Test
    void dosIntermediosQueCompartenUnaParteUsanTodasLasCopiasSinImportarElOrden() {
        for (List<Integer> receta : List.of(List.of(21, 22), List.of(22, 21))) {
            // El 102 solo pide un 1: si al 101 le sobrara uno, aparecería en su camino.
            var from = Map.of(101, receta, 21, List.of(1, 4), 22, List.of(1, 1), 102, List.of(1), 103, List.of(3));
            var catalogo = new CatalogoItems(Set.of(101, 102, 103), Recetas.de(List.of(101, 102, 103), from));
            for (List<Integer> compras : List.of(List.of(1, 1, 22, 1, 21), List.of(1, 21, 1, 1, 22),
                    List.of(1, 1, 1, 21, 22), List.of(1, 4, 1, 1), List.of(22, 1, 4))) {
                List<FilaCampeon.Evento> eventos = new ArrayList<>();
                compras.forEach(item -> eventos.add(compra(300, item)));
                List.of(101, 102, 103).forEach(item -> eventos.add(compra(400, item)));

                assertThat(items(catalogo, fila(true, eventos)).caminos()).as("%s con %s", compras, receta)
                        .extracting(Estadisticas.Camino::componentes).containsExactly(compras, List.of(), List.of());
            }
        }
    }

    @Test
    void comprarDeUnaVezEsUnCaminoYSinCronologiaNoCuenta() {
        var resultado = items(CATALOGO, comprando(true, 101, 104, 103), fila(true, null), fila(false, List.of()),
                comprando(false, 2, 999999, 101));

        // Cuenta la Partida que no llegó a core; el 104 no tiene receta y no tiene camino.
        assertThat(resultado.caminos()).containsExactly(new Estadisticas.Camino(101, 1, 2, List.of()),
                new Estadisticas.Camino(103, 1, 1, List.of()));
    }

    @Test
    void elCaminoEsElMasJugadoConLaReglaDeDesempateYCadaItemSaleUnaVez() {
        FilaCampeon[] core = {comprando(true, 101, 102, 103), comprando(false, 102, 101, 103)};
        assertThat(items(CATALOGO, core).caminos()).extracting(Estadisticas.Camino::item)
                .containsExactlyInAnyOrder(101, 102, 103);

        // Más partidas.
        assertThat(camino(101, core[0], comprando(false, 2, 11, 101), comprando(false, 2, 11, 101)))
                .isEqualTo(new Estadisticas.Camino(101, 2, 3, List.of(2, 11)));
        // A igual cantidad, más victorias; después, los ids menores.
        assertThat(camino(101, comprando(false, 101, 102, 103), comprando(true, 11, 2, 101)).componentes())
                .containsExactly(11, 2);
        assertThat(camino(101, comprando(true, 11, 2, 101, 102, 103), comprando(true, 2, 11, 101)).componentes())
                .containsExactly(2, 11);
    }

    @Test
    void sinCatalogoSoloSalenLosInicialesYSinPartidasElCoreYLasPosicionesVanVacios() {
        var sinCatalogo = items(null, fila(true, List.of(compra(3, 1055))), comprando(true, 101, 102, 103));
        assertThat(sinCatalogo.completosDisponibles()).isFalse();
        assertThat(sinCatalogo.cores()).isNull();
        assertThat(sinCatalogo.opciones()).isNull();
        assertThat(sinCatalogo.caminos()).isNull();
        assertThat(sinCatalogo.iniciales().items()).containsExactly(1055);

        var sinPartidas = items(CATALOGO);
        var vacio = new Estadisticas.ConjuntoItems(0, 0, null, 0, null);
        assertThat(sinPartidas.completosDisponibles()).isTrue();
        assertThat(sinPartidas.iniciales()).isEqualTo(vacio);
        assertThat(sinPartidas.cores()).isEqualTo(new Estadisticas.Cores(0, List.of()));
        assertThat(sinPartidas.caminos()).isEmpty();
        assertThat(sinPartidas.opciones()).containsExactly(
                new Estadisticas.OpcionesDePosicion(4, 0, List.of()),
                new Estadisticas.OpcionesDePosicion(5, 0, List.of()),
                new Estadisticas.OpcionesDePosicion(6, 0, List.of()));
    }
}
