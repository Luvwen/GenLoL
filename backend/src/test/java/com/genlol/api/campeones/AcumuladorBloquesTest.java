package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class AcumuladorBloquesTest {

    private static final int Q = 1;
    private static final int W = 2;
    private static final int E = 3;
    private static final int R = 4;

    /** 18 niveles con Q al máximo primero y W segunda (E queda en 3 puntos). */
    private static final List<Integer> Q_W = List.of(Q, W, E, Q, Q, R, Q, W, Q, W, R, W, W, E, E, R, E, E);

    private static FilaCampeon runas(boolean gano, List<Integer> principales, List<Integer> secundarias,
            List<Integer> fragmentos) {
        return new FilaCampeon(gano, null, null, 8000, principales, 8400, secundarias, fragmentos, null, null);
    }

    private static FilaCampeon pagina(boolean gano, int clave, int... secundarias) {
        return runas(gano, List.of(clave, 9111, 9104, 8014), List.of(secundarias[0], secundarias[1]),
                List.of(5008, 5010, 5001));
    }

    private static FilaCampeon hechizos(boolean gano, Integer uno, Integer otro) {
        return new FilaCampeon(gano, uno, otro, null, null, null, null, null, null, null);
    }

    private static FilaCampeon habilidades(boolean gano, List<Integer> subidas) {
        return new FilaCampeon(gano, null, null, null, null, null, null, null, subidas, null);
    }

    private static AcumuladorBloques acumular(FilaCampeon... filas) {
        var bloques = new AcumuladorBloques(null);
        for (FilaCampeon fila : filas) {
            bloques.accept(fila);
        }
        return bloques;
    }

    @Test
    void sinDatosLosBloquesVanEnCeroYSinContenido() {
        var bloques = acumular(hechizos(true, null, 4), hechizos(true, 4, null));

        assertThat(bloques.runas())
                .isEqualTo(new Estadisticas.Runas(0, 0, null, 0, null, null, null, null, null));
        assertThat(bloques.hechizos()).isEqualTo(new Estadisticas.Hechizos(0, 0, null, 0, null, null));
        assertThat(bloques.habilidades()).isEqualTo(new Estadisticas.Habilidades(0, 0, null, 0, null, null));
    }

    @Test
    void laPaginaDeRunasCuentaComoUnaUnidadYLasSecundariasEnOtroOrdenSonLaMisma() {
        var runas = acumular(pagina(true, 8005, 8473, 8242), pagina(false, 8005, 8242, 8473),
                pagina(true, 8005, 8242, 8473), pagina(true, 8008, 8473, 8242), pagina(true, 8008, 8473, 8242))
                .runas();

        assertThat(runas).isEqualTo(new Estadisticas.Runas(3, 2, new BigDecimal("66.7"), 5, 8000,
                List.of(8005, 9111, 9104, 8014), 8400, List.of(8242, 8473), List.of(5008, 5010, 5001)));
    }

    @Test
    void enEmpateGananLasVictoriasYDespuesLosIdsMenores() {
        assertThat(acumular(pagina(false, 8005, 1, 2), pagina(true, 8008, 1, 2)).runas().principales())
                .startsWith(8008);
        assertThat(acumular(pagina(true, 8008, 1, 2), pagina(true, 8005, 1, 2)).runas().principales())
                .startsWith(8005);
        // Los ids se comparan campo por campo: decide la primera diferencia.
        assertThat(acumular(pagina(true, 8005, 3, 4), pagina(true, 8005, 2, 9)).runas().secundarias())
                .containsExactly(2, 9);
        var hechizos = acumular(hechizos(true, 4, 14), hechizos(true, 4, 7)).hechizos();
        assertThat(List.of(hechizos.hechizo1(), hechizos.hechizo2())).containsExactly(4, 7);
    }

    @Test
    void unBuildAusenteOParcialNoCuentaEnLasRunas() {
        var principales = List.of(8005, 9111, 9104, 8014);
        var secundarias = List.of(8473, 8242);
        var fragmentos = List.of(5008, 5010, 5001);
        var bloques = acumular(hechizos(true, 4, 14), runas(true, null, secundarias, fragmentos),
                runas(true, principales, null, fragmentos), runas(true, principales, secundarias, null),
                runas(true, List.of(8005), secundarias, fragmentos),
                runas(true, principales, List.of(8473, 8242, 1), fragmentos),
                runas(true, principales, secundarias, List.of()),
                new FilaCampeon(true, null, null, null, principales, 8400, secundarias, fragmentos, null, null),
                new FilaCampeon(true, null, null, 8000, principales, null, secundarias, fragmentos, null, null),
                runas(false, principales, secundarias, fragmentos));

        assertThat(bloques.runas().partidasConDato()).isEqualTo(1);
        assertThat(bloques.runas().partidas()).isEqualTo(1);
        assertThat(bloques.runas().winrate()).isEqualTo(new BigDecimal("0.0"));
        assertThat(bloques.hechizos().partidasConDato()).isEqualTo(1);
    }

    @Test
    void losHechizosNoDistinguenLaTeclaYCadaBloqueLlevaSusCantidades() {
        var bloques = acumular(hechizos(true, 4, 14), hechizos(false, 14, 4), hechizos(true, 4, 7),
                pagina(true, 8005, 1, 2), habilidades(false, Q_W));

        assertThat(bloques.hechizos())
                .isEqualTo(new Estadisticas.Hechizos(2, 1, new BigDecimal("50.0"), 3, 4, 14));
        assertThat(bloques.runas().partidas()).isEqualTo(1);
        assertThat(bloques.runas().winrate()).isEqualTo(new BigDecimal("100.0"));
        assertThat(bloques.habilidades().partidas()).isEqualTo(1);
        assertThat(bloques.habilidades().winrate()).isEqualTo(new BigDecimal("0.0"));
    }

    @Test
    void laPrioridadExigeDosHabilidadesAlMaximoYLaTerceraSeDeduce() {
        assertThat(AcumuladorHabilidades.prioridad(Q_W)).containsExactly(Q, W, E);
        assertThat(AcumuladorHabilidades.prioridad(List.of(E, E, E, E, E, Q, Q, Q, Q, Q))).containsExactly(E, Q, W);
        // Con las tres, en el orden en que llegaron al quinto punto; los puntos de más no cambian nada.
        assertThat(AcumuladorHabilidades.prioridad(
                List.of(W, W, W, W, W, E, E, E, E, E, Q, Q, Q, Q, Q, W, W, W))).containsExactly(W, E, Q);
        // La prioridad mira toda la lista, no solo los primeros 18 niveles.
        assertThat(AcumuladorHabilidades.prioridad(
                List.of(Q, Q, Q, Q, Q, R, R, R, R, R, R, R, R, R, W, W, W, W, W))).containsExactly(Q, W, E);
        for (List<Integer> sinDatoSuficiente : List.of(List.<Integer>of(), List.of(Q, Q, Q, Q, Q, W, W, W, W),
                List.of(R, R, R, R, R, Q, Q, Q, Q, Q))) {
            assertThat(AcumuladorHabilidades.prioridad(sinDatoSuficiente)).isNull();
        }

        // Una Partida corta (sin llegar a 18) cuenta; la que no determina prioridad y la que no tiene lista, no.
        var bloque = acumular(habilidades(true, Q_W.subList(0, 13)), habilidades(true, Q_W.subList(0, 6)),
                habilidades(true, null)).habilidades();
        assertThat(bloque.partidas()).isEqualTo(1);
        assertThat(bloque.partidasConDato()).isEqualTo(1);
        assertThat(bloque.prioridad()).containsExactly(Q, W, E);
        assertThat(bloque.niveles()).hasSize(18).startsWith(Q, W, E).endsWith(null, null, null, null, null);
    }

    @Test
    void cadaNivelLlevaLaMasElegidaEntreLasDeLaPrioridadGanadora() {
        List<Integer> otroInicio = new ArrayList<>(Q_W);
        otroInicio.set(0, W);
        otroInicio.set(1, Q);
        List<Integer> larga = new ArrayList<>(Q_W);
        larga.add(E);
        List<Integer> otraPrioridad = List.of(E, E, E, E, E, W, W, W, W, W);

        // Nivel 1: una Q que perdió contra una W que ganó; nivel 2 al revés. Deciden las victorias.
        var bloque = acumular(habilidades(false, larga), habilidades(true, otroInicio),
                habilidades(true, otraPrioridad)).habilidades();
        assertThat(bloque.prioridad()).containsExactly(Q, W, E);
        assertThat(bloque.partidas()).isEqualTo(2);
        assertThat(bloque.partidasConDato()).isEqualTo(3);
        assertThat(bloque.niveles()).hasSize(18).startsWith(W, Q, E);

        // Empate también en victorias: la de id menor.
        assertThat(acumular(habilidades(true, otroInicio), habilidades(true, Q_W)).habilidades().niveles())
                .startsWith(Q, Q, E);
    }
}
