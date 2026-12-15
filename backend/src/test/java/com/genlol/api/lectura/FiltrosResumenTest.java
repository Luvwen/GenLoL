package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.genlol.api.web.ParametroInvalidoException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FiltrosResumenTest {

    @Test
    void sinColaElResumenEsDeTodasYLaSerieDeLpEsSoloDuo() {
        assertThat(FiltrosResumen.colaResumen(null)).isNull();
        assertThat(FiltrosResumen.colaResumen("")).isNull();
        assertThat(FiltrosResumen.colaRango(null)).isEqualTo(420);
    }

    @Test
    void lasColasPermitidasSonListasCerradas() {
        for (String cola : new String[] {"400", "420", "440", "450", "490"}) {
            assertThat(FiltrosResumen.colaResumen(cola)).isEqualTo(Integer.parseInt(cola));
        }
        assertThat(FiltrosResumen.colaRango("440")).isEqualTo(440);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1700", "0", "-420", "0420", "420 ", "abc", "420;DROP", "99999999999"})
    void unaColaFueraDeLaListaDa400(String cola) {
        assertThatThrownBy(() -> FiltrosResumen.colaResumen(cola)).isInstanceOf(ParametroInvalidoException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"400", "450", "1700"})
    void laSerieDeLpSoloAceptaColasConRango(String cola) {
        assertThatThrownBy(() -> FiltrosResumen.colaRango(cola)).isInstanceOf(ParametroInvalidoException.class);
    }

    @Test
    void losDiasSoloAceptanLosPeriodosDelGraficoSinAjusteSilencioso() {
        for (int dias : new int[] {1, 7, 30}) {
            assertThat(FiltrosResumen.dias(dias)).isEqualTo(dias);
        }
        for (int dias : new int[] {0, -1, 2, 90, 91, Integer.MAX_VALUE}) {
            assertThatThrownBy(() -> FiltrosResumen.dias(dias)).isInstanceOf(ParametroInvalidoException.class);
        }
    }
}
