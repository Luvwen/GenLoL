package com.genlol.api.ingesta;

/** Rango de un Perfil en una cola, ya validado y listo para registrar. */
record RangoImportado(int colaId, String tier, String division, int lp, int victorias, int derrotas) {
}
