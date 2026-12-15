package com.genlol.api.evaluacion;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MotorDeEvaluacionTest {

    private static final String[] ROLES = {"TOP", "JUNGLE", "MIDDLE", "BOTTOM", "UTILITY"};

    /** Pesos v1 (los mismos que la migración V6). */
    static final Formula V1 = new Formula((short) 1, "v1", Map.of(
            "TOP", pesos(15, 10, 20, 12.5, 12.5, 10, 20),
            "JUNGLE", pesos(15, 20, 10, 7.5, 7.5, 10, 30),
            "MIDDLE", pesos(15, 15, 25, 12.5, 12.5, 5, 15),
            "BOTTOM", pesos(15, 10, 30, 15, 15, 5, 10),
            "UTILITY", pesos(15, 25, 5, 2.5, 2.5, 35, 15)), Curva.LINEAL);

    /** v2 (KAN-67, migración V16): los pesos de v1 con la curva suave. */
    static final Formula V2 = new Formula((short) 2, "v2", V1.pesosPorRol(), Curva.SUAVE);

    private static Map<Metrica, Double> pesos(double... valores) {
        Map<Metrica, Double> m = new EnumMap<>(Metrica.class);
        for (int i = 0; i < valores.length; i++) {
            m.put(Metrica.values()[i], valores[i]);
        }
        return m;
    }

    /** Participante "promedio": todos iguales salvo lo que cambie el test. */
    private static DatosPartida.Participante jugador(long id) {
        return new DatosPartida.Participante(id, (short) (id <= 5 ? 100 : 200), ROLES[(int) ((id - 1) % 5)], false, null,
                3, 3, 6, 180, 10000, 15000, 20, 5000);
    }

    private static List<DatosPartida.Participante> diez(Map<Long, UnaryOperator<DatosPartida.Participante>> cambios) {
        List<DatosPartida.Participante> lista = new ArrayList<>();
        for (long id = 1; id <= 10; id++) {
            lista.add(cambios.getOrDefault(id, UnaryOperator.identity()).apply(jugador(id)));
        }
        return lista;
    }

    private static DatosPartida partida(List<DatosPartida.Participante> jugadores) {
        return new DatosPartida(1, true, false, 1800, jugadores);
    }

    private static Map<Long, MotorDeEvaluacion.Evaluacion> porId(List<MotorDeEvaluacion.Evaluacion> evaluaciones) {
        Map<Long, MotorDeEvaluacion.Evaluacion> m = new HashMap<>();
        evaluaciones.forEach(e -> m.put(e.participanteId(), e));
        return m;
    }

    private static DatosPartida.Participante con(DatosPartida.Participante p, String rol, int vision) {
        return new DatosPartida.Participante(p.id(), p.equipo(), rol, p.abandono(), p.segundoSalida(), p.asesinatos(),
                p.muertes(), p.asistencias(), p.cs(), p.oro(), p.danoCampeones(), vision, p.danoObjetivos());
    }

    private static DatosPartida.Participante abandono(DatosPartida.Participante p, Integer salida) {
        return new DatosPartida.Participante(p.id(), p.equipo(), p.rol(), true, salida, 0, 1, 0, 20, 2000, 1000, 2, 0);
    }

    private static DatosPartida.Participante escalado(DatosPartida.Participante p, int factor) {
        return new DatosPartida.Participante(p.id(), p.equipo(), p.rol(), false, null, p.asesinatos() * factor,
                p.muertes(), p.asistencias() * factor, p.cs() * factor, p.oro() * factor, p.danoCampeones() * factor,
                p.puntajeVision() * factor, p.danoObjetivos() * factor);
    }

    private static DatosPartida.Participante enCero(DatosPartida.Participante p) {
        return new DatosPartida.Participante(p.id(), p.equipo(), p.rol(), false, null, 0, 5, 0, 0, 0, 0, 0, 0);
    }

    // --- Nota --------------------------------------------------------------

    @Test
    void elPromedioEnTodoDaCinco() {
        assertThat(MotorDeEvaluacion.evaluar(partida(diez(Map.of())), V1))
                .allSatisfy(e -> assertThat(e.nota()).isEqualByComparingTo("5.00"));
    }

    @Test
    void duplicarAlPromedioEnTodoDaDiezYNoMas() {
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(1L, p -> escalado(p, 10)))), V1));

        assertThat(notas.get(1L).nota()).isEqualByComparingTo("10.00");
        assertThat(notas.get(1L).puesto()).isEqualTo(1);
    }

    @Test
    void ceroEnTodoDaCero() {
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(10L, MotorDeEvaluacionTest::enCero))), V1));

        assertThat(notas.get(10L).nota()).isEqualByComparingTo("0.00");
        assertThat(notas.get(10L).puesto()).isEqualTo(10);
    }

    @ParameterizedTest(name = "{0}: doble de visión → {1}")
    @CsvSource({"TOP, 5.50", "JUNGLE, 5.50", "MIDDLE, 5.25", "BOTTOM, 5.25", "UTILITY, 6.75"})
    void cadaRolPonderaSegunSusPesos(String rol, String esperada) {
        // Visión 45 vs 20 de los otros 9: promedio 22,5, justo el doble → puntaje 1 en visión.
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(1L, p -> con(p, rol, 45)))), V1));

        assertThat(notas.get(1L).nota()).isEqualByComparingTo(esperada);
    }

    @Test
    void sinRolUsaElPromedioDeLosPesos() {
        // Promedio de los pesos de visión: (10 + 10 + 5 + 5 + 35) / 5 = 13 → 5 + 5 × 0,13.
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(1L, p -> con(p, null, 45)))), V1));

        assertThat(notas.get(1L).nota()).isEqualByComparingTo("5.65");
    }

    /** KAN-76: con la Fórmula vigente (v1, lineal) un desempeño promedio saca 5. */
    @Test
    void unDesempenoPromedioConLosPesosDeV1Saca5() {
        assertThat(MotorDeEvaluacion.evaluar(partida(diez(Map.of())), V1))
                .hasSize(10).allSatisfy(e -> assertThat(e.nota()).isEqualByComparingTo("5.00"));
    }

    @Test
    void todasLasMetricasEnCeroNoDanErrorNiNaN() {
        List<DatosPartida.Participante> jugadores = diez(Map.of()).stream().map(MotorDeEvaluacionTest::enCero).toList();

        assertThat(MotorDeEvaluacion.evaluar(new DatosPartida(1, true, false, 0, jugadores), V1))
                .hasSize(10).allSatisfy(e -> assertThat(e.nota()).isEqualByComparingTo("5.00"));
    }

    @Test
    void cerosMuertesYPartidaCortaNoRompen() {
        var jugadores = diez(Map.of(1L, p -> new DatosPartida.Participante(p.id(), p.equipo(), p.rol(), false, null,
                30, 0, 0, 0, 0, 0, 0, 0)));

        assertThat(MotorDeEvaluacion.evaluar(new DatosPartida(1, true, false, 0, jugadores), V1))
                .allSatisfy(e -> assertThat(e.nota()).isBetween(BigDecimal.ZERO, BigDecimal.TEN));
    }

    @Test
    void laNotaSiempreEstaEntre0y10YLosPuestosRespetanLaNota() {
        Random azar = new Random(42);
        for (int vuelta = 0; vuelta < 300; vuelta++) {
            List<DatosPartida.Participante> jugadores = new ArrayList<>();
            for (long id = 1; id <= 10; id++) {
                boolean abandona = azar.nextInt(10) == 0;
                jugadores.add(new DatosPartida.Participante(id, (short) (id <= 5 ? 100 : 200),
                        azar.nextInt(6) == 0 ? null : ROLES[azar.nextInt(5)], abandona,
                        abandona && azar.nextBoolean() ? azar.nextInt(2000) : null, azar.nextInt(25), azar.nextInt(15),
                        azar.nextInt(30), azar.nextInt(400), azar.nextInt(25000), azar.nextInt(80000), azar.nextInt(120),
                        azar.nextInt(40000)));
            }
            var evaluaciones = MotorDeEvaluacion.evaluar(new DatosPartida(1, true, false, azar.nextInt(3000), jugadores), V1);

            assertThat(evaluaciones).extracting(MotorDeEvaluacion.Evaluacion::puesto)
                    .containsExactlyInAnyOrder(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
            evaluaciones.stream().filter(e -> e.nota() != null)
                    .forEach(e -> assertThat(e.nota()).isBetween(BigDecimal.ZERO, new BigDecimal("10.00")));
            List<MotorDeEvaluacion.Evaluacion> orden = evaluaciones.stream()
                    .sorted((a, b) -> Integer.compare(a.puesto(), b.puesto())).toList();
            for (int i = 1; i < orden.size(); i++) {
                var anterior = orden.get(i - 1);
                var actual = orden.get(i);
                if (actual.nota() != null) {
                    // Nadie con Nota queda detrás de uno con menor Nota ni de un Abandono.
                    assertThat(anterior.nota()).isNotNull();
                    assertThat(anterior.nota()).isGreaterThanOrEqualTo(actual.nota());
                }
            }
        }
    }

    @Test
    void esDeterministaAunqueCambieElOrdenDeLosParticipantes() {
        var jugadores = new ArrayList<>(diez(Map.of(3L, p -> escalado(p, 2), 7L, MotorDeEvaluacionTest::enCero)));
        var primera = MotorDeEvaluacion.evaluar(partida(jugadores), V1);
        Collections.shuffle(jugadores, new Random(7));

        var segunda = MotorDeEvaluacion.evaluar(partida(jugadores), V1);

        assertThat(porId(segunda)).isEqualTo(porId(primera));
    }

    // --- Fórmula v2: curva suave (KAN-67) -------------------------------------

    @Test
    void conLaCurvaSuaveCadaNotaEsLaDeV1PasadaPorLaCurvaYLosPuestosNoCambian() {
        Random azar = new Random(67);
        int empatesNuevos = 0;
        for (int vuelta = 0; vuelta < 300; vuelta++) {
            List<DatosPartida.Participante> jugadores = new ArrayList<>();
            for (long id = 1; id <= 10; id++) {
                // Dos jugadores muy por encima del resto: Notas altas, donde la curva más aprieta.
                int factor = id <= 2 ? 10 : 1;
                jugadores.add(new DatosPartida.Participante(id, (short) (id <= 5 ? 100 : 200), ROLES[azar.nextInt(5)],
                        azar.nextInt(12) == 0, null, azar.nextInt(1, 10) * factor, azar.nextInt(1, 10), azar.nextInt(1, 10) * factor,
                        azar.nextInt(50, 200) * factor, azar.nextInt(5000, 12000) * factor, azar.nextInt(5000, 20000) * factor,
                        azar.nextInt(10, 40) * factor, azar.nextInt(1000, 9000) * factor));
            }
            var v1 = MotorDeEvaluacion.evaluar(partida(jugadores), V1);
            var v2 = MotorDeEvaluacion.evaluar(partida(jugadores), V2);

            assertThat(v2).extracting(MotorDeEvaluacion.Evaluacion::participanteId)
                    .isEqualTo(v1.stream().map(MotorDeEvaluacion.Evaluacion::participanteId).toList());
            for (int i = 0; i < v1.size(); i++) {
                assertThat(v2.get(i).puesto()).isEqualTo(v1.get(i).puesto());
                assertThat(v2.get(i).desglose()).isEqualTo(v1.get(i).desglose());
                BigDecimal nota = v1.get(i).nota();
                assertThat(v2.get(i).nota()).isEqualTo(nota == null ? null : Curva.SUAVE.aplicar(nota));
                if (i > 0 && nota != null && !nota.equals(v1.get(i - 1).nota()) && v2.get(i).nota().equals(v2.get(i - 1).nota())) {
                    empatesNuevos++;
                }
            }
        }
        // El caso que importa ocurrió: Notas distintas en v1 que la curva muestra iguales.
        assertThat(empatesNuevos).isPositive();
    }

    // --- casos sin Nota -----------------------------------------------------

    @Test
    void unRemakeNoSeEvalua() {
        assertThat(MotorDeEvaluacion.evaluar(new DatosPartida(1, true, true, 200, diez(Map.of())), V1)).isEmpty();
    }

    @Test
    void unaColaNoEvaluableNoSeEvalua() {
        assertThat(MotorDeEvaluacion.evaluar(new DatosPartida(1, false, false, 1200, diez(Map.of())), V1)).isEmpty();
    }

    @Test
    void quienAbandonaNoTieneNotaQuedaUltimoYNoCuentaEnElPromedio() {
        // Mismas kills y daño que el resto (no cambia los % de su equipo), pero oro, CS, visión y
        // objetivos enormes: si contara en el promedio, bajaría la Nota de los otros 9.
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(4L, p -> new DatosPartida.Participante(
                p.id(), p.equipo(), p.rol(), true, 600, p.asesinatos(), p.muertes(), p.asistencias(), p.cs() * 10,
                p.oro() * 10, p.danoCampeones(), p.puntajeVision() * 10, p.danoObjetivos() * 10)))), V1));

        assertThat(notas.get(4L).nota()).isNull();
        assertThat(notas.get(4L).puesto()).isEqualTo(10);
        notas.values().stream().filter(e -> e.participanteId() != 4L)
                .forEach(e -> assertThat(e.nota()).isEqualByComparingTo("5.00"));
    }

    // --- Puesto -------------------------------------------------------------

    @Test
    void entreDosAbandonosElQueSeFueAntesQuedaMasAbajo() {
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(
                2L, p -> abandono(p, 900), 8L, p -> abandono(p, 300), 5L, p -> abandono(p, null)))), V1));

        assertThat(notas.get(2L).puesto()).isEqualTo(8);
        assertThat(notas.get(8L).puesto()).isEqualTo(9);
        assertThat(notas.get(5L).puesto()).isEqualTo(10); // sin dato de salida: último
    }

    @Test
    void elPuestoVaPorNotaYElEmpateSeDesempataPorDanoYLuegoPorId() {
        // Todos iguales (Nota 5): desempata el % de daño (igual) y después el menor id.
        var iguales = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of())), V1));
        for (long id = 1; id <= 10; id++) {
            assertThat(iguales.get(id).puesto()).isEqualTo((int) id);
        }

        var conMejor = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(9L, p -> escalado(p, 2)))), V1));
        assertThat(conMejor.get(9L).puesto()).isEqualTo(1);
    }

    @Test
    void conLaNotaEmpatadaGanaElDeMayorPorcentajeDeDano() {
        // 1 de daño de diferencia: todos siguen en 5,00 al redondear, pero cambia el % de daño.
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(
                6L, p -> danoDe(p, 15001), 1L, p -> danoDe(p, 14999)))), V1));

        assertThat(notas.values()).allSatisfy(e -> assertThat(e.nota()).isEqualByComparingTo("5.00"));
        assertThat(notas.get(6L).puesto()).isEqualTo(1);
        // El de menor id tiene menos daño que todos: queda último pese al id.
        assertThat(notas.get(1L).puesto()).isEqualTo(10);
    }

    private static DatosPartida.Participante danoDe(DatosPartida.Participante p, int dano) {
        return new DatosPartida.Participante(p.id(), p.equipo(), p.rol(), false, null, p.asesinatos(), p.muertes(),
                p.asistencias(), p.cs(), p.oro(), dano, p.puntajeVision(), p.danoObjetivos());
    }

    // --- Desglose (KAN-18) ----------------------------------------------------

    private static MotorDeEvaluacion.Desglose desglose(Map<Long, MotorDeEvaluacion.Evaluacion> notas, long id, Metrica m) {
        return notas.get(id).desglose().get(m);
    }

    @Test
    void elDesgloseTieneLasSieteMetricasConValorYReferenciaDeLosOtros() {
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(1L, p -> escalado(p, 2)))), V1));

        assertThat(notas.get(1L).desglose()).containsOnlyKeys(Metrica.values());
        // KDA: (6 + 12) / 3 = 6 contra (3 + 6) / 3 = 3 de los otros 9.
        assertThat(desglose(notas, 1L, Metrica.KDA).valor()).isEqualByComparingTo("6.0000");
        assertThat(desglose(notas, 1L, Metrica.KDA).referencia()).isEqualByComparingTo("3.0000");
        assertThat(desglose(notas, 1L, Metrica.VISION).valor()).isEqualByComparingTo("40");
        assertThat(desglose(notas, 1L, Metrica.VISION).referencia()).isEqualByComparingTo("20");
        assertThat(desglose(notas, 1L, Metrica.OBJETIVOS).valor()).isEqualByComparingTo("10000");
    }

    @Test
    void laReferenciaNoIncluyeAlPropioJugador() {
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(1L, p -> escalado(p, 2)))), V1));

        // Para el jugador 2 los otros 9 son el 1 (KDA 6) y ocho con KDA 3: (6 + 24) / 9.
        assertThat(desglose(notas, 2L, Metrica.KDA).referencia()).isEqualByComparingTo("3.3333");
        assertThat(desglose(notas, 2L, Metrica.VISION).referencia()).isEqualByComparingTo("22.2222");
    }

    @Test
    void quienAbandonaNoTieneDesgloseYNoCuentaEnLaReferencia() {
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(Map.of(4L, p -> abandono(p, 600)))), V1));

        assertThat(notas.get(4L).desglose()).isEmpty();
        // Los otros 8 evaluados son iguales: la referencia es su valor, sin el que se fue (visión 2).
        assertThat(desglose(notas, 1L, Metrica.VISION).referencia()).isEqualByComparingTo("20");
    }

    @Test
    void conUnSoloEvaluadoLaReferenciaEsCeroSinNaN() {
        Map<Long, UnaryOperator<DatosPartida.Participante>> abandonos = new HashMap<>();
        for (long id = 2; id <= 10; id++) {
            abandonos.put(id, p -> abandono(p, 100));
        }
        var notas = porId(MotorDeEvaluacion.evaluar(partida(diez(abandonos)), V1));

        assertThat(notas.get(1L).desglose().values()).hasSize(7)
                .allSatisfy(d -> assertThat(d.referencia()).isEqualByComparingTo("0"));
    }

    @Test
    void valoresExtremosQuedanAcotadosAloGuardable() {
        var jugadores = diez(Map.of(1L, p -> new DatosPartida.Participante(p.id(), p.equipo(), p.rol(), false, null,
                1, 0, 1, Integer.MAX_VALUE, Integer.MAX_VALUE, 1000, 1, Integer.MAX_VALUE)));

        var notas = porId(MotorDeEvaluacion.evaluar(new DatosPartida(1, true, false, 0, jugadores), V1));

        assertThat(notas.values()).allSatisfy(e -> e.desglose().values().forEach(d -> {
            assertThat(d.valor()).isBetween(BigDecimal.ZERO, new BigDecimal("99999999.9999"));
            assertThat(d.referencia()).isBetween(BigDecimal.ZERO, new BigDecimal("99999999.9999"));
        }));
        assertThat(desglose(notas, 1L, Metrica.ORO_POR_MINUTO).valor()).isEqualByComparingTo("99999999.9999");
    }

    @Test
    void conTodoEnCeroElDesgloseEsCeroContraCero() {
        List<DatosPartida.Participante> jugadores = diez(Map.of()).stream().map(MotorDeEvaluacionTest::enCero).toList();

        var notas = porId(MotorDeEvaluacion.evaluar(partida(jugadores), V1));

        assertThat(desglose(notas, 1L, Metrica.OBJETIVOS).valor()).isEqualByComparingTo("0");
        assertThat(desglose(notas, 1L, Metrica.OBJETIVOS).referencia()).isEqualByComparingTo("0");
    }

    @Test
    void misPesosV1SumanCienEnCadaRol() {
        V1.pesosPorRol().forEach((rol, pesos) ->
                assertThat(pesos.values().stream().mapToDouble(Double::doubleValue).sum()).as(rol).isEqualTo(100.0));
    }
}
