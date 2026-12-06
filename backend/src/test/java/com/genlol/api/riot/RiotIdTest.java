package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RiotIdTest {

    @Test
    void parseaNombreYTag() {
        RiotId id = RiotId.parsear("Hide on bush#KR1");

        assertThat(id.nombre()).isEqualTo("Hide on bush");
        assertThat(id.etiqueta()).isEqualTo("KR1");
        assertThat(id.texto()).isEqualTo("Hide on bush#KR1");
        assertThat(id.toString()).doesNotContain("Hide");
    }

    @Test
    void normalizaEspaciosYUnicode() {
        RiotId id = RiotId.parsear("  Jugador   Uno  # LAS ");
        assertThat(id.nombre()).isEqualTo("Jugador Uno");
        assertThat(id.etiqueta()).isEqualTo("LAS");

        // "é" descompuesta (e + acento) queda igual que la compuesta.
        assertThat(RiotId.parsear("Jose\u0301#LAN").nombre()).isEqualTo("José");
        assertThat(RiotId.parsear("유저이름#KR1").nombre()).isEqualTo("유저이름");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SinTag", "a#LAS", "NombreDemasiadoLargoXX#LAS", "Nombre#AB", "Nombre#ABCDEF",
            "Nom/bre#LAS", "Nombre#L?S", "Uno#Dos#TRES", "../../x#LAS", "Nombre#", "#LAS"})
    void rechazaRiotIdsInvalidos(String texto) {
        assertThatThrownBy(() -> RiotId.parsear(texto)).isInstanceOf(RiotIdInvalidoException.class);
    }

    @Test
    void parseaElRiotIdDeUnaRuta() {
        RiotId id = RiotId.parsearRuta("Hide on bush-KR1");
        assertThat(id.nombre()).isEqualTo("Hide on bush");
        assertThat(id.etiqueta()).isEqualTo("KR1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SinTag", "Nombre-", "-LAS", "Uno-Dos-TRES", "Nombre-TAGLARGO", "..-LAS"})
    void rechazaRutasInvalidas(String texto) {
        assertThatThrownBy(() -> RiotId.parsearRuta(texto)).isInstanceOf(RiotIdInvalidoException.class);
    }

    @Test
    void rechazaNulo() {
        assertThatThrownBy(() -> RiotId.parsear(null)).isInstanceOf(RiotIdInvalidoException.class);
        assertThatThrownBy(() -> RiotId.parsearRuta(null)).isInstanceOf(RiotIdInvalidoException.class);
    }
}
