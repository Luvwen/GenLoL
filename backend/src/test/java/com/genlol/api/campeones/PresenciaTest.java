package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import com.genlol.api.campeones.Presencia.MotivoSinBanRate;
import com.genlol.api.modelo.Rol;

import org.junit.jupiter.api.Test;

/** El pick rate y el ban rate (KAN-114) a partir del Universo. */
class PresenciaTest {

    private static final Map<Integer, Map<Rol, Conteo>> ELEGIDOS = Map.of(7,
            Map.of(Rol.MIDDLE, new Conteo(10, 5), Rol.TOP, new Conteo(1, 0)));

    private static BigDecimal decimal(String valor) {
        return new BigDecimal(valor);
    }

    @Test
    void elPickRateEsSobreTodasLasPartidasYElBanRateSoloSobreLasQueTienenDato() {
        Universo universo = Universo.sinTier(40, ELEGIDOS, 16, Map.of(7, 1, 8, 16));

        assertThat(Presencia.de(7, Rol.MIDDLE, universo))
                .isEqualTo(new Presencia(decimal("25.0"), 40, decimal("6.3"), 1, 16, null));     // 6,25
        assertThat(Presencia.de(7, Rol.TOP, universo))                                          // el ban rate no cambia
                .isEqualTo(new Presencia(decimal("2.5"), 40, decimal("6.3"), 1, 16, null));
        // Muy baneado y nunca elegido: sin Rol aplicado.
        assertThat(Presencia.de(8, null, universo))
                .isEqualTo(new Presencia(decimal("0.0"), 40, decimal("100.0"), 16, 16, null));
        assertThat(Presencia.de(9, Rol.TOP, universo).banRate()).isEqualTo(decimal("0.0"));
    }

    @Test
    void sinBaseNoHayPorcentajes() {
        assertThat(Presencia.de(7, Rol.MIDDLE, Universo.sinTier(40, ELEGIDOS, 0, Map.of())))
                .isEqualTo(new Presencia(decimal("25.0"), 40, null, 0, 0, MotivoSinBanRate.SIN_DATOS));
        assertThat(Presencia.de(7, null, Universo.sinTier(0, Map.of(), 0, Map.of())))
                .isEqualTo(new Presencia(null, 0, null, 0, 0, MotivoSinBanRate.SIN_DATOS));
        assertThat(Presencia.de(7, null, Universo.conTier(0, Map.of())).pickRate()).isNull();
    }

    @Test
    void conTierElPickRateEsPorParticipacionesNoPasaDeCienYNoHayBanRate() {
        assertThat(Presencia.de(7, Rol.MIDDLE, Universo.conTier(400, ELEGIDOS)))
                .isEqualTo(new Presencia(decimal("25.0"), 400, null, null, null, MotivoSinBanRate.FILTRO_DE_RANGO));
        assertThat(Presencia.de(7, Rol.MIDDLE, Universo.conTier(30, ELEGIDOS)).pickRate()).isEqualTo(decimal("100.0"));
    }
}
