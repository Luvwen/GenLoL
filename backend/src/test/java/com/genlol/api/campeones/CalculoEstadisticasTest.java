package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;

import org.junit.jupiter.api.Test;

class CalculoEstadisticasTest {

    private static Estadisticas calcular(Filtros filtros, Map<Rol, Conteo> porRol) {
        return CalculoEstadisticas.calcular(filtros, porRol, new AcumuladorBloques(null));
    }

    @Test
    void elWinrateVaConUnDecimalRedondeadoHaciaArribaYEsNuloSinPartidas() {
        assertThat(CalculoEstadisticas.winrate(new Conteo(3, 2))).isEqualTo(new BigDecimal("66.7"));
        assertThat(CalculoEstadisticas.winrate(new Conteo(3, 1))).isEqualTo(new BigDecimal("33.3"));
        assertThat(CalculoEstadisticas.winrate(new Conteo(16, 1))).isEqualTo(new BigDecimal("6.3"));   // 6,25
        assertThat(CalculoEstadisticas.winrate(new Conteo(4, 4))).isEqualTo(new BigDecimal("100.0"));
        assertThat(CalculoEstadisticas.winrate(new Conteo(4, 0))).isEqualTo(new BigDecimal("0.0"));
        assertThat(CalculoEstadisticas.winrate(Conteo.CERO)).isNull();
    }

    @Test
    void sinRolSeAplicaLaPosicionMasJugadaConDesempatePorOrdenYNulaSinPartidas() {
        var todos = new Filtros(7, null, Tier.GOLD, Plataforma.LA2);
        var porRol = Map.of(Rol.UTILITY, new Conteo(5, 1), Rol.MIDDLE, new Conteo(5, 4), Rol.TOP, new Conteo(1, 1));

        var resultado = calcular(todos, porRol);
        assertThat(resultado.rol()).isEqualTo(Rol.MIDDLE);
        assertThat(resultado.partidas()).isEqualTo(5);
        assertThat(resultado.victorias()).isEqualTo(4);
        assertThat(resultado.tier()).isEqualTo(Tier.GOLD);
        assertThat(resultado.region()).isEqualTo("la2");
        assertThat(resultado.posiciones()).extracting(Estadisticas.Posicion::rol).containsExactly(Rol.values());
        assertThat(resultado.posiciones()).extracting(Estadisticas.Posicion::partidas).containsExactly(1, 0, 5, 0, 5);

        var pedido = calcular(new Filtros(7, Rol.JUNGLE, null, null), porRol);
        assertThat(pedido.rol()).isEqualTo(Rol.JUNGLE);
        assertThat(pedido.partidas()).isZero();
        assertThat(pedido.winrate()).isNull();

        var vacio = calcular(new Filtros(7, null, null, null), Map.of());
        assertThat(vacio.rol()).isNull();
        assertThat(vacio.winrate()).isNull();
        assertThat(vacio.posiciones()).hasSize(5);
    }

    @Test
    void sumaLasPartidasDeLasDosFuentesYDiceCuantasDelRolAplicadoVienenDeLaMuestra() {
        var porRol = Map.of(Rol.MIDDLE, new Conteo(5, 3, 2), Rol.TOP, new Conteo(4, 1, 4));

        var resultado = calcular(new Filtros(7, null, null, null), porRol);
        assertThat(resultado.rol()).isEqualTo(Rol.MIDDLE);
        assertThat(resultado.partidas()).isEqualTo(5);
        assertThat(resultado.partidasMuestra()).isEqualTo(2);
        assertThat(calcular(new Filtros(7, Rol.TOP, null, null), porRol).partidasMuestra())
                .isEqualTo(4);
        assertThat(calcular(new Filtros(7, Rol.JUNGLE, null, null), porRol).partidasMuestra())
                .isZero();
    }
}
