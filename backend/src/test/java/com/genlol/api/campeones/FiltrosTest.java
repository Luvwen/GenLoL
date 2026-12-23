package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.web.ParametroInvalidoException;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class FiltrosTest {

    @Test
    void aceptaLosValoresSinDistinguirMayusculasYLosAusentesSonTodos() {
        assertThat(Filtros.de("103", "middle", "Gold", "LA2"))
                .isEqualTo(new Filtros(103, Rol.MIDDLE, Tier.GOLD, Plataforma.LA2));
        assertThat(Filtros.de("999999", "UTILITY", "challenger", "euw1"))
                .isEqualTo(new Filtros(999999, Rol.UTILITY, Tier.CHALLENGER, Plataforma.EUW1));
        assertThat(Filtros.de("1", null, null, null)).isEqualTo(new Filtros(1, null, null, null));
        assertThat(Filtros.de("1", "", "", "")).isEqualTo(new Filtros(1, null, null, null));
    }

    @Test
    void losInvalidosSeRechazanConUnMensajeFijoQueNoRepiteElValor() {
        for (String id : new String[] {null, "", "0", "01", "-1", "+1", "1000000", "1.5", " 1", "١", "xyz9"}) {
            rechaza(() -> Filtros.de(id, null, null, null), "Campeón inválido: use un id entre 1 y 999999");
        }
        String rol = "Rol inválido: use TOP, JUNGLE, MIDDLE, BOTTOM o UTILITY";
        rechaza(() -> Filtros.de("1", "MEDIO", null, null), rol);
        rechaza(() -> Filtros.de("1", "TOP,MIDDLE", null, null), rol);
        rechaza(() -> Filtros.de("1", null, "MADERA", null), "Tier inválido: use un tier de IRON a CHALLENGER");
        rechaza(() -> Filtros.de("1", null, null, "xx9"), "Región inválida");
    }

    private static void rechaza(ThrowingCallable pedido, String mensaje) {
        assertThatThrownBy(pedido).isInstanceOf(ParametroInvalidoException.class).hasMessage(mensaje);
    }
}
