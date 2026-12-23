package com.genlol.api.campeones;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Agregado de un campeón sobre las Partidas guardadas (índice {@code participante_campeon_rol_idx}, V24) y la
 * Muestra Apex (V25, KAN-111). Una Partida que está en las dos cuenta solo como guardada.
 */
@Repository
class CampeonesRepositorio {

    /** Es una lectura pública: si tarda más que esto, se corta. */
    private static final int TIMEOUT_LECTURA_SEGUNDOS = 2;

    /** Solo Ranked Solo/Duo sin Remakes. Los Abandonos cuentan y entran todos los parches. */
    private static final String GUARDADAS = """
            SELECT p.rol, p.gano, false AS de_muestra
              FROM participante p
              JOIN partida pa ON pa.id = p.partida_id
             WHERE p.campeon_id = :campeon AND p.rol IS NOT NULL AND pa.cola_id = 420 AND NOT pa.es_remake
            """;

    private static final String POR_REGION = " AND pa.region_codigo = :region\n";

    /**
     * Tier del Participante con la misma regla que {@code com.genlol.api.benchmark.TierDelParticipante}
     * (KAN-81): el último {@code rango_registro} del Perfil en la cola de la Partida hasta su inicio; si no
     * hay uno previo, el último de esa cola. Sin ninguno queda nulo y no coincide con ningún tier. Si cambia
     * la regla allá, cambia acá.
     */
    private static final String POR_TIER = """
             AND COALESCE(
                   (SELECT r.tier_codigo FROM rango_registro r
                     WHERE r.perfil_id = p.perfil_id AND r.cola_id = pa.cola_id AND r.registrado_en <= pa.inicio
                     ORDER BY r.registrado_en DESC LIMIT 1),
                   (SELECT r.tier_codigo FROM rango_registro r
                     WHERE r.perfil_id = p.perfil_id AND r.cola_id = pa.cola_id
                     ORDER BY r.registrado_en DESC LIMIT 1)) = :tier
            """;

    /** La muestra ya viene filtrada a Solo/Duo sin Remakes; las que están guardadas no se cuentan dos veces. */
    private static final String MUESTRA = """
             UNION ALL
            SELECT mp.rol, mp.gano, true
              FROM muestra_participante mp
              JOIN muestra_partida m ON m.id = mp.muestra_partida_id
             WHERE mp.campeon_id = :campeon AND mp.rol IS NOT NULL
               AND NOT EXISTS (SELECT 1 FROM partida g WHERE g.riot_id = m.riot_id)
            """;

    private static final String MUESTRA_POR_REGION = " AND m.region_codigo = :region\n";

    private static final String MUESTRA_POR_TIER = " AND mp.tier_codigo = :tier\n";

    private final JdbcClient lectura;

    CampeonesRepositorio(JdbcTemplate plantilla) {
        JdbcTemplate conTimeout = new JdbcTemplate(plantilla.getDataSource());
        conTimeout.setQueryTimeout(TIMEOUT_LECTURA_SEGUNDOS);
        this.lectura = JdbcClient.create(conTimeout);
    }

    /** Partidas y victorias por Rol; los Roles sin Partidas no vienen. {@code tier} y {@code region} nulos = todos. */
    Map<Rol, Conteo> porRol(int campeonId, Tier tier, Plataforma region) {
        String sql = """
                SELECT rol, count(*) AS partidas, count(*) FILTER (WHERE gano) AS victorias,
                       count(*) FILTER (WHERE de_muestra) AS muestra
                  FROM (
                """ + GUARDADAS + (region == null ? "" : POR_REGION) + (tier == null ? "" : POR_TIER)
                + MUESTRA + (region == null ? "" : MUESTRA_POR_REGION) + (tier == null ? "" : MUESTRA_POR_TIER)
                + ") t GROUP BY rol";
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("campeon", campeonId);
        if (region != null) {
            parametros.put("region", region.codigo());
        }
        if (tier != null) {
            parametros.put("tier", tier.name());
        }
        Map<Rol, Conteo> porRol = new EnumMap<>(Rol.class);
        lectura.sql(sql).params(parametros).query(rs -> {
            porRol.put(Rol.valueOf(rs.getString("rol")), new Conteo(rs.getInt("partidas"), rs.getInt("victorias"),
                    rs.getInt("muestra")));
        });
        return porRol;
    }
}
