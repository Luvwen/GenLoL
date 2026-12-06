package com.genlol.api.lectura;

import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.estilo.Rasgo;
import com.genlol.api.estilo.RasgoClasificado;
import com.genlol.api.estilo.RasgosDeEstilo;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Paso de los rasgos de estilo al contrato de la API (KAN-31). */
class MapeoRasgosTest {

    @Test
    void sinDatosQuedaConElEstadoYListasVacias() {
        Respuestas.Rasgos r = MapeoRasgos.aContrato(RasgosDeEstilo.NINGUNO);

        assertThat(r.estado()).isEqualTo("SIN_DATOS");
        assertThat(r.fortalezas()).isEmpty();
        assertThat(r.puntosDebiles()).isEmpty();
    }

    @Test
    void redondeaValorYMediaATresDecimalesYLaDiferenciaAUno() {
        var cs = new RasgoClasificado(Rasgo.CS_10, 72.12345, 55.0005, 31.25, 40);

        Respuestas.Rasgo r = MapeoRasgos.aContrato(
                new RasgosDeEstilo(RasgosDeEstilo.Estado.CLASIFICADO, List.of(cs), List.of())).fortalezas().getFirst();

        assertThat(r.rasgo()).isEqualTo("CS_10");
        assertThat(r.valor()).isEqualByComparingTo("72.123");
        assertThat(r.media()).isEqualByComparingTo("55.001");
        assertThat(r.diferenciaPorcentual()).isEqualByComparingTo("31.3");
        assertThat(r.muestra()).isEqualTo(40);
    }

    @Test
    void conservaLaDiferenciaNegativaDeUnPuntoDebil() {
        var muertes = new RasgoClasificado(Rasgo.MUERTES, 0.4, 0.2083, -92.04, 24);

        Respuestas.Rasgos r = MapeoRasgos.aContrato(
                new RasgosDeEstilo(RasgosDeEstilo.Estado.CLASIFICADO, List.of(), List.of(muertes)));

        assertThat(r.estado()).isEqualTo("CLASIFICADO");
        assertThat(r.puntosDebiles()).singleElement().satisfies(d -> {
            assertThat(d.rasgo()).isEqualTo("MUERTES");
            assertThat(d.diferenciaPorcentual()).isEqualByComparingTo("-92.0");
        });
    }
}
