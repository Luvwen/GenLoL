package com.genlol.api.apex;

/** Estado de una cola del snapshot: sin nada publicado todavía (se está cargando) o con datos. */
public enum EstadoApex {
    CARGANDO,
    DISPONIBLE
}
