package com.genlol.api.evaluacion;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Curva de la Nota (KAN-67). */
class CurvaTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"0.00, 0.00", "5.00, 6.38", "7.00, 8.93", "7.59, 9.69", "7.60, 9.70", "7.61, 9.70", "8.80, 9.85",
            "10.00, 10.00"})
    void laSuaveLlevaCadaNotaAlValorAcordado(BigDecimal nota, BigDecimal esperada) {
        assertThat(Curva.SUAVE.aplicar(nota)).isEqualTo(esperada);
    }

    @Test
    void laSuaveNuncaDecreceNiBajaUnaNotaNiSaleDeCeroADiez() {
        BigDecimal anterior = BigDecimal.ZERO;
        for (int centesimas = 0; centesimas <= 1000; centesimas++) {
            BigDecimal nota = BigDecimal.valueOf(centesimas, 2);
            BigDecimal curvada = Curva.SUAVE.aplicar(nota);

            assertThat(curvada).as("Nota %s", nota).isGreaterThanOrEqualTo(anterior).isGreaterThanOrEqualTo(nota)
                    .isLessThanOrEqualTo(BigDecimal.TEN);
            // Sin saltos, tampoco en el codo: un centésimo mueve la Nota dos como mucho.
            assertThat(curvada.subtract(anterior)).as("salto en %s", nota).isLessThanOrEqualTo(new BigDecimal("0.02"));
            anterior = curvada;
        }
    }

    @Test
    void laLinealNoCambiaLaNota() {
        assertThat(Curva.LINEAL.aplicar(new BigDecimal("7.65"))).isEqualTo(new BigDecimal("7.65"));
    }
}
