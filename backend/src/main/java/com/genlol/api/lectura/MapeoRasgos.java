package com.genlol.api.lectura;

import com.genlol.api.estilo.RasgoClasificado;
import com.genlol.api.estilo.RasgosDePersonaje;
import com.genlol.api.estilo.RasgosDeEstilo;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Rasgos de estilo al contrato (KAN-31): valor y media con 3 decimales, diferencia con 1 (lo que se muestra). */
final class MapeoRasgos {

    private MapeoRasgos() {
    }

    static Respuestas.Rasgos aContrato(RasgosDeEstilo rasgos) {
        return new Respuestas.Rasgos(rasgos.estado().name(), aContrato(rasgos.fortalezas()),
                aContrato(rasgos.puntosDebiles()));
    }

    static Respuestas.RasgosPersonaje aContrato(int campeonId, RasgosDePersonaje rasgos) {
        return new Respuestas.RasgosPersonaje(rasgos.estado().name(), campeonId, rasgos.rol(), rasgos.partidasUsadas(),
                aContrato(rasgos.fortalezas()), aContrato(rasgos.puntosDebiles()));
    }

    private static List<Respuestas.Rasgo> aContrato(List<RasgoClasificado> lista) {
        return lista.stream()
                .map(r -> new Respuestas.Rasgo(r.rasgo().name(), redondeo(r.valor(), 3), redondeo(r.media(), 3),
                        redondeo(r.diferenciaPorcentual(), 1), r.muestra()))
                .toList();
    }

    private static BigDecimal redondeo(double valor, int decimales) {
        return BigDecimal.valueOf(valor).setScale(decimales, RoundingMode.HALF_UP);
    }
}
