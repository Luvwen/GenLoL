package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EstadoNotaTest {

    @Test
    void elRemakeGanaSobreTodo() {
        assertThat(EstadoNota.de(true, true, true, false)).isEqualTo(EstadoNota.REMAKE);
        assertThat(EstadoNota.de(true, false, false, false)).isEqualTo(EstadoNota.REMAKE);
    }

    @Test
    void unaColaNoEvaluableNoLlevaNota() {
        assertThat(EstadoNota.de(false, false, false, false)).isEqualTo(EstadoNota.COLA_NO_EVALUABLE);
    }

    @Test
    void enColaEvaluableDistingueNotaAbandonoYPendiente() {
        assertThat(EstadoNota.de(false, true, false, true)).isEqualTo(EstadoNota.EVALUADA);
        assertThat(EstadoNota.de(false, true, true, true)).isEqualTo(EstadoNota.ABANDONO);
        assertThat(EstadoNota.de(false, true, false, false)).isEqualTo(EstadoNota.PENDIENTE);
    }
}
