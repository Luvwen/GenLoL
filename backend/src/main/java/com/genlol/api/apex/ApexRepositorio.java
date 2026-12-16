package com.genlol.api.apex;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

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

    /** Los jugadores de los dos snapshots publicados, cruzados por PUUID; nulo en la cola donde no están. */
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
                       f.derrotas AS f_d, f.veterano AS f_ve, f.inactivo AS f_in, f.nuevo AS f_nu, f.racha AS f_ra
                FROM solo s
                FULL OUTER JOIN flex f ON s.puuid = f.puuid""")
                .param("region", region)
                .param("colaSolo", ColaApex.SOLO.colaId()).param("colaFlex", ColaApex.FLEX.colaId())
                .query((rs, n) -> new JugadorApex(rs.getString("puuid"), entrada(rs, "s"), entrada(rs, "f")))
                .list();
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
