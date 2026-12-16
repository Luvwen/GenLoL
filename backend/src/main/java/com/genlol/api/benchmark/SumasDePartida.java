package com.genlol.api.benchmark;

import com.genlol.api.evaluacion.CalculoMetricas;
import com.genlol.api.evaluacion.DatosPartida;
import com.genlol.api.evaluacion.Metrica;
import com.genlol.api.modelo.Rol;
import java.util.Comparator;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Lo que una Partida aporta a los benchmarks: suma y cantidad por (tier, Rol, Métrica) y por
 * (Rol, Métrica). Puro. Los mapas van ordenados por clave: los upserts toman los locks siempre en el
 * mismo orden y dos importaciones simultáneas no se traban.
 */
record SumasDePartida(SortedMap<ClaveTier, Suma> porTier, SortedMap<ClaveRol, Suma> porRol) {

    record Suma(double suma, long cantidad) {
    }

    record ClaveTier(String tier, String rol, String metrica) implements Comparable<ClaveTier> {
        private static final Comparator<ClaveTier> ORDEN = Comparator.comparing(ClaveTier::tier)
                .thenComparing(ClaveTier::rol).thenComparing(ClaveTier::metrica);

        @Override
        public int compareTo(ClaveTier otra) {
            return ORDEN.compare(this, otra);
        }
    }

    record ClaveRol(String rol, String metrica) implements Comparable<ClaveRol> {
        private static final Comparator<ClaveRol> ORDEN = Comparator.comparing(ClaveRol::rol)
                .thenComparing(ClaveRol::metrica);

        @Override
        public int compareTo(ClaveRol otra) {
            return ORDEN.compare(this, otra);
        }
    }

    /**
     * Cola no evaluable o Remake: nada que sumar. Si no, cada Participante con Rol conocido y sin
     * Abandono aporta sus 7 Métricas (las no finitas se descartan) al Rol y, si tiene tier, también al
     * tier.
     *
     * @param tiers tier por id de Participante; ausente = sin tier
     */
    static SumasDePartida de(DatosPartida datos, Map<Long, Tier> tiers) {
        SortedMap<ClaveTier, Suma> porTier = new TreeMap<>();
        SortedMap<ClaveRol, Suma> porRol = new TreeMap<>();
        SumasDePartida vacia = new SumasDePartida(porTier, porRol);
        if (!datos.colaEvaluable() || datos.remake()) {
            return vacia;
        }
        Map<Long, Map<Metrica, Double>> valores = CalculoMetricas.valores(datos.participantes(), datos.duracionSegundos());
        for (DatosPartida.Participante p : datos.participantes()) {
            Rol rol = rolDe(p.rol());
            if (rol == null || p.abandono()) {
                continue;
            }
            Tier tier = tiers.get(p.id());
            for (Map.Entry<Metrica, Double> v : valores.get(p.id()).entrySet()) {
                double valor = v.getValue();
                if (!Double.isFinite(valor)) {
                    continue;
                }
                porRol.merge(new ClaveRol(rol.name(), v.getKey().name()), new Suma(valor, 1), SumasDePartida::sumar);
                if (tier != null) {
                    porTier.merge(new ClaveTier(tier.name(), rol.name(), v.getKey().name()), new Suma(valor, 1),
                            SumasDePartida::sumar);
                }
            }
        }
        return vacia;
    }

    private static Suma sumar(Suma a, Suma b) {
        return new Suma(a.suma() + b.suma(), a.cantidad() + b.cantidad());
    }

    private static Rol rolDe(String codigo) {
        if (codigo == null) {
            return null;
        }
        for (Rol r : Rol.values()) {
            if (r.name().equals(codigo)) {
                return r;
            }
        }
        return null;
    }
}
