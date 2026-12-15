package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.DatosRiot.entero;

import com.genlol.api.riot.PartidaRiot;

/**
 * Datos de la pestaña Equipos (KAN-79) de un Participante. Todo es opcional: un dato que falta o no
 * cierra queda null sin invalidar la Partida.
 *
 * <p>Campos de Match-v5: {@code totalDamageTaken}, {@code wardsPlaced} (centinelas colocadas),
 * {@code wardsKilled} (destruidas), {@code detectorWardsPlaced} (centinelas de control colocadas) y
 * {@code summonerLevel}.
 */
record DatosEquipos(
        Integer danoRecibido,
        Short centinelasColocadas,
        Short centinelasDestruidas,
        Short centinelasControl,
        Short nivelInvocador) {

    static final int NIVEL_MAXIMO = 10_000;

    static final DatosEquipos VACIO = new DatosEquipos(null, null, null, null, null);

    static DatosEquipos de(PartidaRiot.Participante p) {
        Integer nivel = entero(p.summonerLevel(), 1, NIVEL_MAXIMO);
        return new DatosEquipos(
                entero(p.totalDamageTaken(), 0, Integer.MAX_VALUE),
                corto(entero(p.wardsPlaced(), 0, Short.MAX_VALUE)),
                corto(entero(p.wardsKilled(), 0, Short.MAX_VALUE)),
                corto(entero(p.detectorWardsPlaced(), 0, Short.MAX_VALUE)),
                corto(nivel));
    }

    private static Short corto(Integer valor) {
        return valor == null ? null : valor.shortValue();
    }
}
