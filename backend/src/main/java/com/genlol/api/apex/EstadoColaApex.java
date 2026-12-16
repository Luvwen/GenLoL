package com.genlol.api.apex;

import java.time.Instant;

/** Estado de una cola; {@code actualizadoEn} es nulo mientras está cargando. */
public record EstadoColaApex(EstadoApex estado, Instant actualizadoEn) {
    static final EstadoColaApex CARGANDO = new EstadoColaApex(EstadoApex.CARGANDO, null);
}
