package com.genlol.api.ingesta;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;

/**
 * Recuerda por un rato los Riot ID que no existen, para no repetir la consulta a Riot (cuota) y no
 * servir de oráculo masivo. Tamaño acotado: si se llena, se vacía.
 */
class CacheNoEncontrados {

    private static final int MAXIMO = 10_000;

    private final Duration ttl;
    private final Clock reloj;
    private final Map<String, Instant> vencimientos = new ConcurrentHashMap<>();

    CacheNoEncontrados(Duration ttl, Clock reloj) {
        this.ttl = ttl;
        this.reloj = reloj;
    }

    boolean contiene(RiotId id, Plataforma plataforma) {
        String clave = clave(id, plataforma);
        Instant vence = vencimientos.get(clave);
        if (vence == null) {
            return false;
        }
        if (!reloj.instant().isBefore(vence)) {
            vencimientos.remove(clave, vence);
            return false;
        }
        return true;
    }

    void agregar(RiotId id, Plataforma plataforma) {
        if (vencimientos.size() >= MAXIMO) {
            vencimientos.clear();
        }
        vencimientos.put(clave(id, plataforma), reloj.instant().plus(ttl));
    }

    private static String clave(RiotId id, Plataforma plataforma) {
        return plataforma.codigo() + "/" + id.nombre().toLowerCase(Locale.ROOT) + "#" + id.etiqueta().toLowerCase(Locale.ROOT);
    }
}
