package com.genlol.api.campeones;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;

import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lecturas de un campeón sobre las Partidas guardadas (índice {@code participante_campeon_rol_idx}, V24) y la
 * Muestra Apex (V25, KAN-111). Una Partida que está en las dos cuenta solo como guardada.
 */
@Repository
class CampeonesRepositorio {

    /** Es una lectura pública: si tarda más que esto, se corta. */
    private static final int TIMEOUT_LECTURA_SEGUNDOS = 2;

    /** Filas que se traen por viaje al leer las del campeón: no quedan todas en memoria. */
    private static final int FILAS_POR_VIAJE = 500;

    private static final String GUARDADAS = """
              FROM participante p
              JOIN partida pa ON pa.id = p.partida_id
            """;

    /** Una Partida sin build sigue contando. */
    private static final String CON_BUILD = " LEFT JOIN participante_build b ON b.participante_id = p.id\n";

    /** Solo Ranked Solo/Duo sin Remakes. Los Abandonos cuentan y entran todos los parches. */
    private static final String DONDE_GUARDADAS = """
             WHERE pa.cola_id = 420 AND NOT pa.es_remake
            """;

    private static final String DEL_CAMPEON = " AND p.campeon_id = :campeon AND p.rol IS NOT NULL\n";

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
    private static final String DONDE_MUESTRA = """
             WHERE NOT EXISTS (SELECT 1 FROM partida g WHERE g.riot_id = m.riot_id)
            """;

    private static final String MUESTRA = """
              FROM muestra_participante mp
              JOIN muestra_partida m ON m.id = mp.muestra_partida_id
            """ + DONDE_MUESTRA;

    private static final String MUESTRA_DEL_CAMPEON = " AND mp.campeon_id = :campeon AND mp.rol IS NOT NULL\n";

    private static final String MUESTRA_POR_REGION = " AND m.region_codigo = :region\n";

    private static final String MUESTRA_POR_TIER = " AND mp.tier_codigo = :tier\n";

    private final JdbcClient lectura;
    private final TransactionTemplate foto;

    CampeonesRepositorio(JdbcTemplate plantilla, PlatformTransactionManager tm) {
        JdbcTemplate conTimeout = new JdbcTemplate(plantilla.getDataSource());
        conTimeout.setQueryTimeout(TIMEOUT_LECTURA_SEGUNDOS);
        // Solo tiene efecto dentro de una transacción: con autocommit, pgjdbc trae todo de una vez.
        conTimeout.setFetchSize(FILAS_POR_VIAJE);
        this.lectura = JdbcClient.create(conTimeout);
        this.foto = new TransactionTemplate(tm);
        foto.setReadOnly(true);
        foto.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    /**
     * Ejecuta {@code consultas} en una transacción de solo lectura REPEATABLE READ: todas ven lo mismo. La base corta
     * además cada viaje, también los siguientes de un cursor, que el timeout de la consulta no cubre.
     */
    <T> T enLaMismaFoto(Supplier<T> consultas) {
        return foto.execute(estado -> {
            lectura.sql("SET LOCAL statement_timeout = '" + TIMEOUT_LECTURA_SEGUNDOS + "s'").update();
            return consultas.get();
        });
    }

    /** Partidas y victorias por Rol; los Roles sin Partidas no vienen. {@code tier} y {@code region} nulos = todos. */
    Map<Rol, Conteo> porRol(int campeonId, Tier tier, Plataforma region) {
        String sql = "SELECT rol, count(*) AS partidas, count(*) FILTER (WHERE gano) AS victorias,\n"
                + "       count(*) FILTER (WHERE de_muestra) AS muestra\n  FROM (\n"
                + "SELECT p.rol, p.gano, false AS de_muestra\n" + GUARDADAS + dondeGuardadas(tier, region) + DEL_CAMPEON
                + " UNION ALL\nSELECT mp.rol, mp.gano, true\n" + MUESTRA + filtrosDeMuestra(tier, region)
                + MUESTRA_DEL_CAMPEON + ") t GROUP BY rol";
        Map<Rol, Conteo> porRol = new EnumMap<>(Rol.class);
        lectura.sql(sql).params(delCampeon(campeonId, tier, region)).query(rs -> {
            porRol.put(Rol.valueOf(rs.getString("rol")), new Conteo(rs.getInt("partidas"), rs.getInt("victorias"),
                    rs.getInt("muestra")));
        });
        return porRol;
    }

    /**
     * Entrega una a una las Partidas del campeón en {@code rol}, con los filtros y exclusiones de {@link #porRol}.
     * Para que lleguen de a tandas se llama dentro de {@link #enLaMismaFoto}. Cada viaje tiene
     * su timeout y la lectura entera, un tope que se mira en cada fila: en el peor caso suma un viaje más.
     *
     * @throws QueryTimeoutException si la lectura pasa de {@value #TIMEOUT_LECTURA_SEGUNDOS} segundos
     */
    void filas(int campeonId, Rol rol, Tier tier, Plataforma region, Consumer<FilaCampeon> consumidor) {
        String sql = """
                SELECT p.gano, p.hechizo1, p.hechizo2, b.estilo_principal, b.runas_principales, p.estilo_secundario,
                       b.runas_secundarias, b.fragmentos, b.habilidades, b.evento_segundos, b.evento_items,
                       b.evento_ventas
                """ + GUARDADAS + CON_BUILD + dondeGuardadas(tier, region) + DEL_CAMPEON + " AND p.rol = :rol\n" + """
                 UNION ALL
                SELECT mp.gano, mp.hechizo1, mp.hechizo2, mp.estilo_principal, mp.runas_principales,
                       mp.estilo_secundario, mp.runas_secundarias, mp.fragmentos, mp.habilidades, mp.evento_segundos,
                       mp.evento_items, mp.evento_ventas
                """ + MUESTRA + filtrosDeMuestra(tier, region) + MUESTRA_DEL_CAMPEON + " AND mp.rol = :rol\n";
        Map<String, Object> parametros = delCampeon(campeonId, tier, region);
        parametros.put("rol", rol.name());
        long limite = System.nanoTime() + Duration.ofSeconds(TIMEOUT_LECTURA_SEGUNDOS).toNanos();
        lectura.sql(sql).params(parametros).query(rs -> {
            if (System.nanoTime() - limite > 0) {
                throw new QueryTimeoutException("La lectura de las Partidas del campeón superó el tiempo máximo");
            }
            consumidor.accept(fila(rs));
        });
    }

    /**
     * Lo que comparten todos los campeones para el pick rate, el ban rate (KAN-114) y la categoría (KAN-115): recorre las dos fuentes
     * enteras, con las exclusiones de {@link #porRol} y en una sola foto, así que nunca se elige más de lo que se
     * jugó. Con {@code tier} no se leen los baneos: son de la Partida y no de un Participante.
     */
    Universo universo(Tier tier, Plataforma region) {
        return enLaMismaFoto(() -> {
            Map<String, Object> parametros = parametros(tier, region);
            Map<Integer, Map<Rol, Conteo>> elegidos = new HashMap<>();
            int participaciones = 0;
            for (Eleccion e : lectura.sql("SELECT campeon_id, rol, count(*) AS partidas,\n"
                    + "       count(*) FILTER (WHERE gano) AS victorias\n  FROM (\n"
                    + "SELECT p.campeon_id, p.rol, p.gano\n" + GUARDADAS + dondeGuardadas(tier, region)
                    + " UNION ALL\nSELECT mp.campeon_id, mp.rol, mp.gano\n" + MUESTRA + filtrosDeMuestra(tier, region)
                    + ") t GROUP BY campeon_id, rol").params(parametros)
                    .query((rs, n) -> new Eleccion(rs.getInt("campeon_id"), rs.getString("rol"),
                            new Conteo(rs.getInt("partidas"), rs.getInt("victorias"))))
                    .list()) {
                participaciones += e.conteo().partidas();
                if (e.rol() != null) {
                    elegidos.computeIfAbsent(e.campeon(), c -> new EnumMap<>(Rol.class))
                            .put(Rol.valueOf(e.rol()), e.conteo());
                }
            }
            if (tier != null) {
                return Universo.conTier(participaciones, elegidos);
            }
            String partidas = "SELECT pa.baneos FROM partida pa" + dondeGuardadas(null, region)
                    + " UNION ALL\nSELECT m.baneos FROM muestra_partida m" + DONDE_MUESTRA
                    + filtrosDeMuestra(null, region);
            Map<Integer, Integer> baneados = new HashMap<>();
            lectura.sql("SELECT campeon, count(*) AS veces FROM (\n" + partidas
                    + ") t CROSS JOIN LATERAL unnest(t.baneos) AS campeon GROUP BY campeon").params(parametros)
                    .query(rs -> {
                        baneados.put(rs.getInt("campeon"), rs.getInt("veces"));
                    });
            return lectura.sql("SELECT count(*) AS partidas, count(baneos) AS con_dato FROM (\n" + partidas + ") t")
                    .params(parametros)
                    .query((rs, n) -> Universo.sinTier(rs.getInt("partidas"), elegidos, rs.getInt("con_dato"),
                            baneados))
                    .single();
        });
    }

    /** Lo que se jugó un campeón en un Rol; {@code rol} nulo si Riot no lo informó. */
    private record Eleccion(int campeon, String rol, Conteo conteo) {
    }

    private static String dondeGuardadas(Tier tier, Plataforma region) {
        return DONDE_GUARDADAS + (region == null ? "" : POR_REGION) + (tier == null ? "" : POR_TIER);
    }

    private static String filtrosDeMuestra(Tier tier, Plataforma region) {
        return (region == null ? "" : MUESTRA_POR_REGION) + (tier == null ? "" : MUESTRA_POR_TIER);
    }

    private static Map<String, Object> delCampeon(int campeonId, Tier tier, Plataforma region) {
        Map<String, Object> parametros = parametros(tier, region);
        parametros.put("campeon", campeonId);
        return parametros;
    }

    private static Map<String, Object> parametros(Tier tier, Plataforma region) {
        Map<String, Object> parametros = new HashMap<>();
        if (region != null) {
            parametros.put("region", region.codigo());
        }
        if (tier != null) {
            parametros.put("tier", tier.name());
        }
        return parametros;
    }

    private static FilaCampeon fila(ResultSet rs) throws SQLException {
        return new FilaCampeon(rs.getBoolean("gano"), entero(rs, "hechizo1"), entero(rs, "hechizo2"),
                entero(rs, "estilo_principal"), lista(rs, "runas_principales"), entero(rs, "estilo_secundario"),
                lista(rs, "runas_secundarias"), lista(rs, "fragmentos"), lista(rs, "habilidades"),
                eventos(rs));
    }

    /** Nulos sin dato. Los CHECK de la base aseguran que los tres arreglos vienen juntos y con el mismo largo. */
    private static List<FilaCampeon.Evento> eventos(ResultSet rs) throws SQLException {
        List<Integer> segundos = lista(rs, "evento_segundos");
        List<Integer> items = lista(rs, "evento_items");
        Array ventas = rs.getArray("evento_ventas");
        if (segundos == null || items == null || ventas == null) {
            return null;
        }
        Object[] vendidos = (Object[]) ventas.getArray();
        List<FilaCampeon.Evento> eventos = new ArrayList<>(segundos.size());
        for (int i = 0; i < segundos.size(); i++) {
            eventos.add(new FilaCampeon.Evento(segundos.get(i), items.get(i), (Boolean) vendidos[i]));
        }
        return eventos;
    }

    private static Integer entero(ResultSet rs, String columna) throws SQLException {
        int valor = rs.getInt(columna);
        return rs.wasNull() ? null : valor;
    }

    /** Nula sin dato. Los CHECK de la base no dejan elementos nulos ni más de una dimensión. */
    private static List<Integer> lista(ResultSet rs, String columna) throws SQLException {
        Array arreglo = rs.getArray(columna);
        if (arreglo == null) {
            return null;
        }
        return Arrays.stream((Object[]) arreglo.getArray()).map(valor -> ((Number) valor).intValue()).toList();
    }
}
