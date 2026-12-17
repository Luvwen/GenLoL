package com.genlol.api.apex;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.genlol.api.riot.ColaApex;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Persistencia del snapshot Apex (KAN-89). Los instantes llegan como parámetros (reloj inyectable de
 * quien llama), no de {@code now()} de SQL.
 */
@Repository
public class ApexRepositorio {

    private static final Logger log = LoggerFactory.getLogger(ApexRepositorio.class);

    private static final int LOTE = 1_000;

    /** Espera tras la primera falla de un jugador y tope de la espera (KAN-90). */
    static final Duration BACKOFF_JUGADOR_INICIAL = Duration.ofMinutes(10);
    static final Duration BACKOFF_JUGADOR_MAXIMO = Duration.ofHours(24);

    private static final String INSERTAR_ENTRADA = """
            INSERT INTO apex_entrada (snapshot_id, puuid, tier_codigo, liga_puntos, division, victorias, derrotas,
                veterano, inactivo, nuevo, racha)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""";

    private final JdbcClient jdbc;
    private final JdbcTemplate plantilla;
    private final TransactionTemplate tx;

    ApexRepositorio(JdbcClient jdbc, JdbcTemplate plantilla, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.plantilla = plantilla;
        this.tx = tx;
    }

    /**
     * Toma el refresco de forma atómica: solo si lo publicado venció ({@code ttl}), nadie lo tiene
     * tomado (o su lease venció) y no está en espera por una falla. Con varias instancias, una sola gana.
     *
     * @return true si este llamador debe refrescar; {@code ahora} es el instante del lease que después
     *         deben presentar {@link #publicar} y {@link #registrarFalla}
     */
    /** La base guarda microsegundos: se trunca para que el instante del lease compare igual al releerlo. */
    private static Timestamp ts(Instant instante) {
        return Timestamp.from(instante.truncatedTo(ChronoUnit.MICROS));
    }

    boolean tomarRefresco(String region, int cola, Instant ahora, Duration ttl, Duration lease) {
        return jdbc.sql("""
                UPDATE apex_estado SET refresco_tomado_en = :ahora
                WHERE region_codigo = :region AND cola_id = :cola
                  AND (actualizado_en IS NULL OR actualizado_en < :vencimientoTtl)
                  AND (refresco_tomado_en IS NULL OR refresco_tomado_en < :vencimientoLease)
                  AND (proximo_intento_en IS NULL OR proximo_intento_en <= :ahora)""")
                .param("ahora", ts(ahora))
                .param("vencimientoTtl", ts(ahora.minus(ttl)))
                .param("vencimientoLease", ts(ahora.minus(lease)))
                .param("region", region).param("cola", cola)
                .update() == 1;
    }

    /**
     * Guarda el snapshot nuevo, lo publica y borra los anteriores de la región y cola (autorizado en
     * KAN-89: solo se conserva el publicado), todo en una transacción: si algo falla, el anterior queda.
     * Solo publica quien aún tiene el lease ({@code tomadoEn}); si lo perdió (venció y lo tomó otro), aborta
     * sin insertar ni purgar.
     */
    void publicar(String region, int cola, Collection<FilaApex> filas, Instant ahora, Instant tomadoEn) {
        tx.executeWithoutResult(s -> {
            long id = jdbc.sql("""
                    INSERT INTO apex_snapshot (region_codigo, cola_id, creado_en, total_entradas)
                    VALUES (:region, :cola, :ahora, :total) RETURNING id""")
                    .param("region", region).param("cola", cola).param("ahora", ts(ahora))
                    .param("total", filas.size())
                    .query(Long.class).single();
            plantilla.batchUpdate(INSERTAR_ENTRADA, filas, LOTE, (ps, f) -> {
                EntradaApex e = f.entrada();
                ps.setLong(1, id);
                ps.setString(2, f.puuid());
                ps.setString(3, e.tier());
                ps.setInt(4, e.ligaPuntos());
                ps.setString(5, e.division());
                ps.setInt(6, e.victorias());
                ps.setInt(7, e.derrotas());
                ps.setBoolean(8, e.veterano());
                ps.setBoolean(9, e.inactivo());
                ps.setBoolean(10, e.nuevo());
                ps.setBoolean(11, e.racha());
            });
            int actualizadas = jdbc.sql("""
                    UPDATE apex_estado
                    SET snapshot_publicado_id = :id, actualizado_en = :ahora, refresco_tomado_en = NULL,
                        fallas_consecutivas = 0, proximo_intento_en = NULL
                    WHERE region_codigo = :region AND cola_id = :cola AND refresco_tomado_en = :tomadoEn""")
                    .param("id", id).param("ahora", ts(ahora)).param("tomadoEn", ts(tomadoEn))
                    .param("region", region).param("cola", cola).update();
            if (actualizadas != 1) {
                log.warn("Snapshot Apex descartado, lease perdido: región={} cola={}", region, cola);
                throw new IllegalStateException("Lease del refresco Apex perdido");
            }
            jdbc.sql("DELETE FROM apex_snapshot WHERE region_codigo = :region AND cola_id = :cola AND id <> :id")
                    .param("region", region).param("cola", cola).param("id", id).update();
        });
    }

    /**
     * Suma una falla, suelta el refresco y fija desde cuándo se puede reintentar. Lo publicado no se toca.
     * Solo si el lease {@code tomadoEn} sigue vigente: si otro lo tomó, no hace nada.
     */
    void registrarFalla(String region, int cola, Instant proximoIntento, Instant tomadoEn) {
        jdbc.sql("""
                UPDATE apex_estado
                SET fallas_consecutivas = fallas_consecutivas + 1, refresco_tomado_en = NULL,
                    proximo_intento_en = :proximo
                WHERE region_codigo = :region AND cola_id = :cola AND refresco_tomado_en = :tomadoEn""")
                .param("proximo", ts(proximoIntento)).param("tomadoEn", ts(tomadoEn))
                .param("region", region).param("cola", cola).update();
    }

    /**
     * Toma el ciclo de enriquecimiento (KAN-90) de forma atómica: solo si ya hay un snapshot publicado y
     * nadie lo tomó dentro de {@code lease}. El lease no se suelta al terminar: así también es el intervalo
     * mínimo entre ciclos de esa región y cola, también con varias instancias.
     *
     * @return true si este llamador debe correr el ciclo
     */
    boolean tomarEnriquecimiento(String region, int cola, Instant ahora, Duration lease) {
        return jdbc.sql("""
                UPDATE apex_estado SET enriquecimiento_tomado_en = :ahora
                WHERE region_codigo = :region AND cola_id = :cola
                  AND snapshot_publicado_id IS NOT NULL
                  AND (enriquecimiento_tomado_en IS NULL OR enriquecimiento_tomado_en < :vencimientoLease)""")
                .param("ahora", ts(ahora))
                .param("vencimientoLease", ts(ahora.minus(lease)))
                .param("region", region).param("cola", cola)
                .update() == 1;
    }

    /**
     * PUUID del snapshot publicado que falta enriquecer: sin fila en {@code apex_jugador} o con la consulta
     * vencida ({@code ttl}), sin estar en espera por una falla. Del mejor al peor: tier, luego LP.
     */
    List<String> pendientesDeEnriquecer(String region, int cola, Instant ahora, Duration ttl, int limite) {
        return jdbc.sql("""
                SELECT e.puuid
                FROM apex_entrada e
                JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                JOIN tier t ON t.codigo = e.tier_codigo
                LEFT JOIN apex_jugador j ON j.puuid = e.puuid
                WHERE st.region_codigo = :region AND st.cola_id = :cola
                  AND (j.puuid IS NULL OR j.consultado_en IS NULL OR j.consultado_en < :vencimientoTtl)
                  AND (j.proximo_intento_en IS NULL OR j.proximo_intento_en <= :ahora)
                ORDER BY t.orden DESC, e.liga_puntos DESC, e.puuid
                LIMIT :limite""")
                .param("region", region).param("cola", cola)
                .param("ahora", ts(ahora)).param("vencimientoTtl", ts(ahora.minus(ttl)))
                .param("limite", limite)
                .query(String.class).list();
    }

    /**
     * Guarda el Riot ID (ya validado). Con la fila existente solo cambia nombre y etiqueta; el ícono, la
     * fecha de consulta y las fallas quedan como estaban: solo {@link #guardarIcono} (la consulta completa)
     * las reinicia, así un summoner-v4 que falla siempre mantiene su backoff creciente.
     */
    void guardarCuenta(String puuid, String nombreJuego, String etiqueta) {
        jdbc.sql("""
                INSERT INTO apex_jugador (puuid, nombre_juego, etiqueta) VALUES (:puuid, :nombre, :etiqueta)
                ON CONFLICT (puuid) DO UPDATE
                SET nombre_juego = EXCLUDED.nombre_juego, etiqueta = EXCLUDED.etiqueta""")
                .param("puuid", puuid).param("nombre", nombreJuego).param("etiqueta", etiqueta).update();
    }

    /**
     * Cierra la consulta del jugador: guarda el ícono y la fecha. Un ícono nulo (inválido o faltante) no pisa
     * el guardado.
     */
    void guardarIcono(String puuid, Integer iconoId, Instant ahora) {
        jdbc.sql("""
                INSERT INTO apex_jugador (puuid, icono_id, consultado_en) VALUES (:puuid, :icono, :ahora)
                ON CONFLICT (puuid) DO UPDATE
                SET icono_id = COALESCE(EXCLUDED.icono_id, apex_jugador.icono_id), consultado_en = EXCLUDED.consultado_en,
                    fallas = 0, proximo_intento_en = NULL""")
                .param("puuid", puuid).param("icono", iconoId, Types.INTEGER).param("ahora", ts(ahora)).update();
    }

    /**
     * Suma una falla del jugador y lo deja en espera con backoff exponencial (10 min × 2^fallas, tope 24 h).
     * No toca nombre, etiqueta ni ícono guardados.
     */
    void registrarFalla(String puuid, Instant ahora) {
        jdbc.sql("""
                INSERT INTO apex_jugador (puuid, fallas, proximo_intento_en)
                VALUES (:puuid, 1, CAST(:ahora AS timestamptz) + make_interval(secs => :inicial))
                ON CONFLICT (puuid) DO UPDATE
                SET fallas = apex_jugador.fallas + 1,
                    proximo_intento_en = CAST(:ahora AS timestamptz) + make_interval(secs =>
                        LEAST(:inicial * power(2, LEAST(apex_jugador.fallas, 10)), :maximo))""")
                .param("puuid", puuid).param("ahora", ts(ahora))
                .param("inicial", (double) BACKOFF_JUGADOR_INICIAL.toSeconds())
                .param("maximo", (double) BACKOFF_JUGADOR_MAXIMO.toSeconds())
                .update();
    }

    /**
     * Toma el ciclo del Resumen Apex (KAN-101) de forma atómica: solo si nadie lo tomó dentro de
     * {@code lease}. El lease no se suelta al terminar: es el intervalo mínimo entre ciclos del cluster,
     * también con varias instancias.
     *
     * @return el turno (región que empieza este ciclo, 0 a 3), o vacío si otro lo tiene
     */
    Optional<Integer> tomarCicloResumen(Instant ahora, Duration lease) {
        return jdbc.sql("""
                UPDATE apex_resumen_estado SET tomado_en = :ahora
                WHERE id = 1 AND (tomado_en IS NULL OR tomado_en < :vencimientoLease)
                RETURNING turno""")
                .param("ahora", ts(ahora)).param("vencimientoLease", ts(ahora.minus(lease)))
                .query(Integer.class).optional();
    }

    /** Fija la región que empieza el próximo ciclo (0 a 3). */
    void guardarTurnoResumen(int turno) {
        jdbc.sql("UPDATE apex_resumen_estado SET turno = :turno WHERE id = 1").param("turno", turno).update();
    }

    /**
     * PUUID de la región al que le toca el Resumen Apex: del snapshot publicado, sin resumen o con el cálculo
     * vencido ({@code ttl}), sin estar en espera por una falla. Los que nunca tuvieron resumen van antes que
     * los vencidos; después, los de Solo/Duo del mejor al peor (tier, LP) y por último los que solo están
     * en Flex, también por tier y LP.
     */
    Optional<String> siguienteParaResumen(String region, Instant ahora, Duration ttl) {
        return jdbc.sql("""
                WITH solo AS (
                    SELECT e.puuid, e.tier_codigo, e.liga_puntos FROM apex_entrada e
                    JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                    WHERE st.region_codigo = :region AND st.cola_id = :colaSolo
                ), flex AS (
                    SELECT e.puuid, e.tier_codigo, e.liga_puntos FROM apex_entrada e
                    JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                    WHERE st.region_codigo = :region AND st.cola_id = :colaFlex
                ), candidatos AS (
                    SELECT puuid, tier_codigo, liga_puntos, 0 AS grupo FROM solo
                    UNION ALL
                    SELECT f.puuid, f.tier_codigo, f.liga_puntos, 1 FROM flex f
                    WHERE NOT EXISTS (SELECT 1 FROM solo s WHERE s.puuid = f.puuid)
                )
                SELECT c.puuid
                FROM candidatos c
                JOIN tier t ON t.codigo = c.tier_codigo
                LEFT JOIN apex_resumen r ON r.puuid = c.puuid
                WHERE (r.calculado_en IS NULL OR r.calculado_en < :vencimientoTtl)
                  AND (r.proximo_intento_en IS NULL OR r.proximo_intento_en <= :ahora)
                ORDER BY (r.calculado_en IS NULL) DESC, c.grupo, t.orden DESC, c.liga_puntos DESC, c.puuid
                LIMIT 1""")
                .param("region", region)
                .param("colaSolo", ColaApex.SOLO.colaId()).param("colaFlex", ColaApex.FLEX.colaId())
                .param("ahora", ts(ahora)).param("vencimientoTtl", ts(ahora.minus(ttl)))
                .query(String.class).optional();
    }

    /**
     * Guarda el resumen calculado y limpia las fallas. Si el jugador todavía no tiene fila en
     * {@code apex_jugador} (aún sin enriquecer) la crea antes, con un upsert que no pisa nada.
     */
    void guardarResumen(String puuid, ResumenApex resumen, Instant ahora) {
        String roles = "{" + String.join(",", resumen.roles()) + "}";      // solo nombres de Rol
        String campeones = "{" + resumen.campeones().stream().map(String::valueOf)
                .collect(Collectors.joining(",")) + "}";      // solo enteros
        tx.executeWithoutResult(s -> {
            asegurarJugador(puuid);
            jdbc.sql("""
                    INSERT INTO apex_resumen (puuid, roles, campeones, partidas_analizadas, calculado_en)
                    VALUES (:puuid, CAST(:roles AS text[]), CAST(:campeones AS integer[]), :partidas, :ahora)
                    ON CONFLICT (puuid) DO UPDATE
                    SET roles = EXCLUDED.roles, campeones = EXCLUDED.campeones,
                        partidas_analizadas = EXCLUDED.partidas_analizadas, calculado_en = EXCLUDED.calculado_en,
                        fallas = 0, proximo_intento_en = NULL""")
                    .param("puuid", puuid).param("roles", roles).param("campeones", campeones)
                    .param("partidas", resumen.partidasAnalizadas()).param("ahora", ts(ahora)).update();
        });
    }

    /**
     * Suma una falla al resumen del jugador y lo deja en espera con backoff exponencial (10 min × 2^fallas,
     * tope 24 h), en columnas propias de {@code apex_resumen}. No toca un resumen ya calculado.
     */
    void registrarFallaResumen(String puuid, Instant ahora) {
        tx.executeWithoutResult(s -> {
            asegurarJugador(puuid);
            jdbc.sql("""
                    INSERT INTO apex_resumen (puuid, fallas, proximo_intento_en)
                    VALUES (:puuid, 1, CAST(:ahora AS timestamptz) + make_interval(secs => :inicial))
                    ON CONFLICT (puuid) DO UPDATE
                    SET fallas = apex_resumen.fallas + 1,
                        proximo_intento_en = CAST(:ahora AS timestamptz) + make_interval(secs =>
                            LEAST(:inicial * power(2, LEAST(apex_resumen.fallas, 10)), :maximo))""")
                    .param("puuid", puuid).param("ahora", ts(ahora))
                    .param("inicial", (double) BACKOFF_JUGADOR_INICIAL.toSeconds())
                    .param("maximo", (double) BACKOFF_JUGADOR_MAXIMO.toSeconds())
                    .update();
        });
    }

    /** La fila de {@code apex_jugador} que exige la FK del resumen; si ya existe, no cambia nada. */
    private void asegurarJugador(String puuid) {
        jdbc.sql("INSERT INTO apex_jugador (puuid) VALUES (:puuid) ON CONFLICT (puuid) DO NOTHING")
                .param("puuid", puuid).update();
    }

    int fallasConsecutivas(String region, int cola) {
        return jdbc.sql("SELECT fallas_consecutivas FROM apex_estado WHERE region_codigo = :region AND cola_id = :cola")
                .param("region", region).param("cola", cola).query(Integer.class).optional().orElse(0);
    }

    /** Estado de cada cola de la región; una cola sin snapshot publicado está cargando. */
    Map<ColaApex, EstadoColaApex> estados(String region) {
        Map<ColaApex, EstadoColaApex> estados = new EnumMap<>(ColaApex.class);
        for (ColaApex cola : ColaApex.values()) {
            estados.put(cola, EstadoColaApex.CARGANDO);
        }
        jdbc.sql("""
                SELECT cola_id, actualizado_en FROM apex_estado
                WHERE region_codigo = :region AND snapshot_publicado_id IS NOT NULL""")
                .param("region", region)
                .query((rs, n) -> {
                    int colaId = rs.getInt("cola_id");
                    for (ColaApex cola : ColaApex.values()) {
                        if (cola.colaId() == colaId) {
                            estados.put(cola, new EstadoColaApex(EstadoApex.DISPONIBLE,
                                    rs.getTimestamp("actualizado_en").toInstant()));
                        }
                    }
                    return colaId;
                }).list();
        return estados;
    }

    /**
     * Los jugadores de los dos snapshots publicados, cruzados por PUUID; nulo en la cola donde no están.
     * Con su Riot ID e ícono si ya se enriquecieron (KAN-90), nulos si no.
     */
    List<JugadorApex> jugadores(String region) {
        return jdbc.sql("""
                WITH solo AS (
                    SELECT e.* FROM apex_entrada e
                    JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                    WHERE st.region_codigo = :region AND st.cola_id = :colaSolo
                ), flex AS (
                    SELECT e.* FROM apex_entrada e
                    JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                    WHERE st.region_codigo = :region AND st.cola_id = :colaFlex
                )
                SELECT COALESCE(s.puuid, f.puuid) AS puuid,
                       s.tier_codigo AS s_tier, s.liga_puntos AS s_lp, s.division AS s_div, s.victorias AS s_v,
                       s.derrotas AS s_d, s.veterano AS s_ve, s.inactivo AS s_in, s.nuevo AS s_nu, s.racha AS s_ra,
                       f.tier_codigo AS f_tier, f.liga_puntos AS f_lp, f.division AS f_div, f.victorias AS f_v,
                       f.derrotas AS f_d, f.veterano AS f_ve, f.inactivo AS f_in, f.nuevo AS f_nu, f.racha AS f_ra,
                       j.nombre_juego, j.etiqueta, j.icono_id
                FROM solo s
                FULL OUTER JOIN flex f ON s.puuid = f.puuid
                LEFT JOIN apex_jugador j ON j.puuid = COALESCE(s.puuid, f.puuid)""")
                .param("region", region)
                .param("colaSolo", ColaApex.SOLO.colaId()).param("colaFlex", ColaApex.FLEX.colaId())
                .query((rs, n) -> new JugadorApex(rs.getString("puuid"), entrada(rs, "s"), entrada(rs, "f"),
                        rs.getString("nombre_juego"), rs.getString("etiqueta"), (Integer) rs.getObject("icono_id")))
                .list();
    }

    /** Jugadores del leaderboard: entradas del snapshot publicado de la cola pedida en las regiones dadas. */
    int totalLeaderboard(ColaApex cola, Collection<String> regiones, FiltroLeaderboard filtro) {
        var consulta = jdbc.sql("""
                SELECT count(*)
                FROM apex_entrada e
                JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                """ + (filtro.activo() ? "JOIN apex_resumen r ON r.puuid = e.puuid\n" : "") + """
                WHERE st.cola_id = :cola AND st.region_codigo IN (:regiones)""" + condicion(filtro))
                .param("cola", cola.colaId()).param("regiones", regiones);
        return parametros(consulta, filtro).query(Integer.class).single();
    }

    /** KAN-102: condición del filtro (SQL fijo, los valores van siempre como parámetros). */
    private static String condicion(FiltroLeaderboard filtro) {
        return (filtro.rol() != null ? " AND :rol = ANY(r.roles)" : "")
                + (filtro.campeon() != null ? " AND :campeon = ANY(r.campeones)" : "");
    }

    private static JdbcClient.StatementSpec parametros(JdbcClient.StatementSpec consulta, FiltroLeaderboard filtro) {
        if (filtro.rol() != null) {
            consulta = consulta.param("rol", filtro.rol());
        }
        if (filtro.campeon() != null) {
            consulta = consulta.param("campeon", filtro.campeon());
        }
        return consulta;
    }

    /**
     * Una página del leaderboard (KAN-91), del mejor al peor: tier, LP y, para un orden estable, región y
     * PUUID. Trae también la entrada de la otra cola (misma región y mismo PUUID, nula si no está) y el Riot
     * ID e ícono si ya se enriquecieron y su Resumen Apex (KAN-101) si ya se calculó. El PUUID no sale de aquí.
     * Con filtro de rol o campeón (KAN-102) el JOIN al resumen es interno: los jugadores sin resumen quedan fuera.
     */
    List<FilaLeaderboard> paginaLeaderboard(ColaApex cola, Collection<String> regiones, FiltroLeaderboard filtro,
            int desde, int limite) {
        ColaApex otra = cola == ColaApex.SOLO ? ColaApex.FLEX : ColaApex.SOLO;
        var consulta = jdbc.sql("""
                SELECT st.region_codigo,
                       e.tier_codigo AS p_tier, e.liga_puntos AS p_lp, e.division AS p_div, e.victorias AS p_v,
                       e.derrotas AS p_d, e.veterano AS p_ve, e.inactivo AS p_in, e.nuevo AS p_nu, e.racha AS p_ra,
                       o.tier_codigo AS o_tier, o.liga_puntos AS o_lp, o.division AS o_div, o.victorias AS o_v,
                       o.derrotas AS o_d, o.veterano AS o_ve, o.inactivo AS o_in, o.nuevo AS o_nu, o.racha AS o_ra,
                       j.nombre_juego, j.etiqueta, j.icono_id, r.roles, r.campeones
                FROM apex_entrada e
                JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                JOIN tier t ON t.codigo = e.tier_codigo
                LEFT JOIN apex_estado so ON so.region_codigo = st.region_codigo AND so.cola_id = :otra
                LEFT JOIN apex_entrada o ON o.snapshot_id = so.snapshot_publicado_id AND o.puuid = e.puuid
                LEFT JOIN apex_jugador j ON j.puuid = e.puuid
                """ + (filtro.activo() ? "JOIN" : "LEFT JOIN") + """
                 apex_resumen r ON r.puuid = e.puuid
                WHERE st.cola_id = :cola AND st.region_codigo IN (:regiones)""" + condicion(filtro) + """

                ORDER BY t.orden DESC, e.liga_puntos DESC, st.region_codigo, e.puuid
                LIMIT :limite OFFSET :desde""")
                .param("cola", cola.colaId()).param("otra", otra.colaId()).param("regiones", regiones)
                .param("limite", limite).param("desde", desde);
        return parametros(consulta, filtro)
                .query((rs, n) -> new FilaLeaderboard(rs.getString("region_codigo"), entrada(rs, "p"), entrada(rs, "o"),
                        rs.getString("nombre_juego"), rs.getString("etiqueta"), (Integer) rs.getObject("icono_id"),
                        textos(rs, "roles"), enteros(rs, "campeones")))
                .list();
    }

    /** Un {@code text[]} de la fila; vacío si no hay resumen (LEFT JOIN nulo). */
    private static List<String> textos(ResultSet rs, String columna) throws SQLException {
        Array valor = rs.getArray(columna);
        return valor == null ? List.of() : List.of((String[]) valor.getArray());
    }

    private static List<Integer> enteros(ResultSet rs, String columna) throws SQLException {
        Array valor = rs.getArray(columna);
        return valor == null ? List.of() : List.of((Integer[]) valor.getArray());
    }

    private static EntradaApex entrada(ResultSet rs, String p) throws SQLException {
        String tier = rs.getString(p + "_tier");
        if (tier == null) {
            return null;
        }
        return new EntradaApex(tier, rs.getInt(p + "_lp"), rs.getString(p + "_div"), rs.getInt(p + "_v"),
                rs.getInt(p + "_d"), rs.getBoolean(p + "_ve"), rs.getBoolean(p + "_in"), rs.getBoolean(p + "_nu"),
                rs.getBoolean(p + "_ra"));
    }
}
