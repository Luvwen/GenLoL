package com.genlol.api.benchmark;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Regla del tier de un Participante (KAN-81): el último snapshot de {@code rango_registro} del Perfil
 * en la cola de la Partida con {@code registrado_en <= inicio}; si no hay uno previo, el último de esa
 * cola (el rango actual); si no hay ninguno, sin tier. Puro.
 */
final class TierDelParticipante {

    /** Un snapshot de rango ya filtrado por Perfil y cola. */
    record Registro(Instant registradoEn, String tierCodigo) {
    }

    private TierDelParticipante() {
    }

    static Optional<Tier> de(List<Registro> registros, Instant inicioPartida) {
        Optional<Registro> previo = registros.stream()
                .filter(r -> !r.registradoEn().isAfter(inicioPartida))
                .max(java.util.Comparator.comparing(Registro::registradoEn));
        Optional<Registro> elegido = previo.isPresent() ? previo
                : registros.stream().max(java.util.Comparator.comparing(Registro::registradoEn));
        return elegido.flatMap(r -> Tier.deCodigo(r.tierCodigo()));
    }
}
