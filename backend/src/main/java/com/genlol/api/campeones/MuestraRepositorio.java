package com.genlol.api.campeones;

import java.sql.Types;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.genlol.api.ingesta.PartidaParaMuestra;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

/** Persistencia de la Muestra Apex (V25, KAN-111). */
@Repository
class MuestraRepositorio {

    /** Clave del advisory lock que serializa los guardados para que el tope de Partidas sea estricto. */
    static final long BLOQUEO_MUESTRA = 0x6D75657374726131L;

    enum Guardado { GUARDADA, REPETIDA, LLENA }

    /**
     * Un participante listo para guardar: sin PUUID.
     *
     * @param build nulo sin cronología: habilidades y compras quedan nulas
     */
    record Fila(PartidaParaMuestra.Participante participante, String tier, PartidaParaMuestra.Build build) {
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    MuestraRepositorio(JdbcClient jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    boolean hayLugar(int maximoPartidas, long maximoBytes) {
        return jdbc.sql("""
                SELECT (SELECT count(*) FROM muestra_partida) < :partidas
                       AND pg_database_size(current_database()) < :bytes""")
                .param("partidas", maximoPartidas).param("bytes", maximoBytes)
                .query(Boolean.class).single();
    }

    Set<String> existentes(Collection<String> ids) {
        return new HashSet<>(jdbc.sql("SELECT riot_id FROM muestra_partida WHERE riot_id IN (:ids)")
                .param("ids", ids).query(String.class).list());
    }

    /** Tier de cada PUUID en el snapshot Solo/Duo publicado de la región; los que no están no vienen. */
    Map<String, String> tiers(String region, Collection<String> puuids) {
        Map<String, String> tiers = new HashMap<>();
        jdbc.sql("""
                SELECT e.puuid, e.tier_codigo
                  FROM apex_entrada e
                  JOIN apex_estado st ON st.snapshot_publicado_id = e.snapshot_id
                 WHERE st.region_codigo = :region AND st.cola_id = 420 AND e.puuid IN (:puuids)""")
                .param("region", region).param("puuids", puuids)
                .query(rs -> {
                    tiers.put(rs.getString("puuid"), rs.getString("tier_codigo"));
                });
        return tiers;
    }

    /**
     * La Partida y sus 10 participantes en una transacción: entra completa o no entra.
     *
     * @param baneos nula si no se sabe, vacía si nadie baneó
     */
    Guardado guardar(String riotId, String region, LocalDate dia, String parche, List<Integer> baneos,
            List<Fila> filas, int maximoPartidas) {
        return tx.execute(estado -> {
            // Sin esto, un guardado trabado esperaría el lock sin límite y con él el hilo del ciclo.
            jdbc.sql("SET LOCAL lock_timeout = '5s'").update();
            jdbc.sql("SELECT pg_advisory_xact_lock(:clave)").param("clave", BLOQUEO_MUESTRA)
                    .query((rs, n) -> 0).single();
            // Ya con el lock: la cuenta ve lo que confirmaron los guardados anteriores.
            if (jdbc.sql("SELECT count(*) FROM muestra_partida").query(Long.class).single() >= maximoPartidas) {
                return Guardado.LLENA;
            }
            var id = jdbc.sql("""
                    INSERT INTO muestra_partida (riot_id, region_codigo, dia, parche, baneos)
                    VALUES (:riotId, :region, :dia, :parche, CAST(:baneos AS integer[]))
                    ON CONFLICT (riot_id) DO NOTHING
                    RETURNING id""")
                    .param("riotId", riotId).param("region", region).param("dia", dia)
                    .param("parche", parche, Types.VARCHAR)
                    .param("baneos", arreglo(baneos, v -> v), Types.VARCHAR)
                    .query(Long.class).optional();
            if (id.isEmpty()) {
                return Guardado.REPETIDA;
            }
            filas.forEach(fila -> participante(id.get(), fila));
            return Guardado.GUARDADA;
        });
    }

    private void participante(long partida, Fila fila) {
        PartidaParaMuestra.Participante p = fila.participante();
        List<Integer> habilidades = fila.build() == null ? null : fila.build().habilidades();
        List<PartidaParaMuestra.Compra> compras = fila.build() == null ? null : fila.build().compras();
        jdbc.sql("""
                INSERT INTO muestra_participante (muestra_partida_id, campeon_id, rol, gano, tier_codigo, hechizo1,
                    hechizo2, estilo_principal, estilo_secundario, runas_principales, runas_secundarias, fragmentos,
                    habilidades, evento_segundos, evento_items, evento_ventas)
                VALUES (:partida, :campeon, :rol, :gano, :tier, :hechizo1, :hechizo2, :estilo, :secundario,
                    CAST(:principales AS integer[]), CAST(:secundarias AS integer[]), CAST(:fragmentos AS integer[]),
                    CAST(:habilidades AS smallint[]), CAST(:segundos AS integer[]), CAST(:items AS integer[]),
                    CAST(:ventas AS boolean[]))""")
                .param("partida", partida).param("campeon", p.campeonId()).param("rol", p.rol(), Types.VARCHAR)
                .param("gano", p.gano()).param("tier", fila.tier(), Types.VARCHAR)
                .param("hechizo1", p.hechizo1(), Types.INTEGER).param("hechizo2", p.hechizo2(), Types.INTEGER)
                .param("estilo", p.estiloPrincipal(), Types.INTEGER)
                .param("secundario", p.estiloSecundario(), Types.INTEGER)
                .param("principales", arreglo(p.runasPrincipales(), v -> v), Types.VARCHAR)
                .param("secundarias", arreglo(p.runasSecundarias(), v -> v), Types.VARCHAR)
                .param("fragmentos", arreglo(p.fragmentos(), v -> v), Types.VARCHAR)
                .param("habilidades", arreglo(habilidades, v -> v), Types.VARCHAR)
                .param("segundos", arreglo(compras, PartidaParaMuestra.Compra::segundo), Types.VARCHAR)
                .param("items", arreglo(compras, PartidaParaMuestra.Compra::itemId), Types.VARCHAR)
                .param("ventas", arreglo(compras, PartidaParaMuestra.Compra::venta), Types.VARCHAR)
                .update();
    }

    /** Literal de array de Postgres. Solo para números y booleanos: no escapa texto. */
    private static <T> String arreglo(List<T> valores, Function<T, Object> campo) {
        return valores == null ? null
                : valores.stream().map(v -> String.valueOf(campo.apply(v))).collect(Collectors.joining(",", "{", "}"));
    }
}
