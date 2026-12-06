package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.genlol.api.web.ParametroInvalidoException;

import org.junit.jupiter.api.Test;

class PaginadoTest {

    @Test
    void calculaDesdeDondeLeer() {
        assertThat(new Paginado(3, 20).desde()).isEqualTo(60);
        assertThat(Paginado.primera()).isEqualTo(new Paginado(0, 20));
    }

    @Test
    void aceptaLosBordes() {
        assertThat(new Paginado(0, 1).tamano()).isEqualTo(1);
        assertThat(new Paginado(Paginado.PAGINA_MAXIMA, Paginado.TAMANO_MAXIMO).pagina()).isEqualTo(500);
    }

    @Test
    void rechazaPaginasYTamanosFueraDeRango() {
        assertThatThrownBy(() -> new Paginado(-1, 20)).isInstanceOf(ParametroInvalidoException.class);
        assertThatThrownBy(() -> new Paginado(501, 20)).isInstanceOf(ParametroInvalidoException.class);
        assertThatThrownBy(() -> new Paginado(0, 0)).isInstanceOf(ParametroInvalidoException.class);
        assertThatThrownBy(() -> new Paginado(0, 51)).isInstanceOf(ParametroInvalidoException.class);
    }
}
