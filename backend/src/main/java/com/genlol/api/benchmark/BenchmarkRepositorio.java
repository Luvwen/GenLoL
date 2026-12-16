package com.genlol.api.benchmark;

import com.genlol.api.evaluacion.DatosPartida;
import com.genlol.api.evaluacion.Metrica;
import com.genlol.api.modelo.Rol;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Tablas {@code benchmark_tier_rol}, {@code benchmark_rol} y {@code benchmark_partida} (V22). */
@Repository
class BenchmarkRepositorio {

    /** Una Partida lista para acumular: sus datos, su inicio y el rango de cada Participante. */
    record Partida(DatosPartida datos, Instant inicio, Map<Long, Long> perfilPorParticipante, int colaId) {
    }

    private final JdbcClient jdbc;
    private final JdbcTemplate plantilla;

    BenchmarkRepositorio(JdbcClient jdbc, JdbcTemplate plantilla) {
        this.jdbc = jdbc;
        this.plantilla = plantilla;
    }

    /**
     * Marca la Partida como acumulada. Si dos transacciones lo intentan a la vez, la segunda espera a
     * la primera y luego no inserta.
     *
     * @return verdadero si la marca es nueva (hay que acumular); falso si ya estaba
     */
    boolean marcar(long partidaId) {
        return jdbc.sql("INSERT INTO benchmark_partida (partida_id) VALUES (:id) ON CONFLICT (partida_id) DO NOTHING")
                .param("id", partidaId).update() == 1;
    }

    Optional<Partida> partida(long partidaId) {
        record Cabecera(boolean evaluable, boolean remake, int duracion, Instant inicio, int cola) {
        }
        Optional<Cabecera> cabecera = jdbc.sql("""
                        SELECT c.evaluable, p.es_remake, p.duracion_segundos, p.inicio, p.cola_id
                          FROM partida p JOIN cola c ON c.id = p.cola_id WHERE p.id = :id""")
                .param("id", partidaId)
                .query((rs, n) -> new Cabecera(rs.getBoolean("evaluable"), rs.getBoolean("es_remake"),
                        rs.getInt("duracion_segundos"), rs.getTimestamp("inicio").toInstant(), rs.getInt("cola_id")))
                .optional();
        return cabecera.map(c -> {
            Map<Long, Long> perfiles = new HashMap<>();
            List<DatosPartida.Participante> participantes = jdbc.sql("""
                            SELECT id, perfil_id, equipo, rol, abandono, segundo_salida, asesinatos, muertes, asistencias,
                                   cs, oro, dano_campeones, puntaje_vision, dano_objetivos
                              FROM participante WHERE partida_id = :id ORDER BY id""")
                    .param("id", partidaId)
                    .query((rs, n) -> {
                        perfiles.put(rs.getLong("id"), rs.getLong("perfil_id"));
                        return new DatosPartida.Participante(rs.getLong("id"), rs.getShort("equipo"), rs.getString("rol"),
                                rs.getBoolean("abandono"), (Integer) rs.getObject("segundo_salida"),
                                rs.getInt("asesinatos"), rs.getInt("muertes"), rs.getInt("asistencias"), rs.getInt("cs"),
                                rs.getInt("oro"), rs.getInt("dano_campeones"), rs.getInt("puntaje_vision"),
                                rs.getInt("dano_objetivos"));
                    })
                    .list();
            return new Partida(new DatosPartida(partidaId, c.evaluable(), c.remake(), c.duracion(), participantes),
                    c.inicio(), perfiles, c.cola());
        });
    }

    /** Snapshots de rango de estos Perfiles en la cola, por Perfil. Una sola consulta. */
    Map<Long, List<TierDelParticipante.Registro>> rangos(Iterable<Long> perfilIds, int colaId) {
        List<Long> ids = new ArrayList<>();
        perfilIds.forEach(ids::add);
        Map<Long, List<TierDelParticipante.Registro>> rangos = new HashMap<>();
        if (ids.isEmpty()) {
            return rangos;
        }
        jdbc.sql("SELECT perfil_id, tier_codigo, registrado_en FROM rango_registro WHERE cola_id = :cola AND perfil_id IN (:ids)")
                .param("cola", colaId).param("ids", ids)
                .query((rs, n) -> rangos.computeIfAbsent(rs.getLong("perfil_id"), k -> new ArrayList<>())
                        .add(new TierDelParticipante.Registro(rs.getTimestamp("registrado_en").toInstant(),
                                rs.getString("tier_codigo"))))
                .list();
        return rangos;
    }

    /**
     * Suma lo de una Partida. Las filas van en el orden de la clave (los mapas vienen ordenados) y la
     * tabla por tier siempre antes que la del Rol: dos importaciones simultáneas se esperan en vez de
     * trabarse.
     */
    void sumar(SumasDePartida sumas) {
        List<Map.Entry<SumasDePartida.ClaveTier, SumasDePartida.Suma>> porTier = List.copyOf(sumas.porTier().entrySet());
        if (!porTier.isEmpty()) {
            plantilla.batchUpdate("""
                    INSERT INTO benchmark_tier_rol (tier_codigo, rol_codigo, metrica_codigo, suma, cantidad)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (tier_codigo, rol_codigo, metrica_codigo) DO UPDATE
                       SET suma = benchmark_tier_rol.suma + EXCLUDED.suma,
                           cantidad = benchmark_tier_rol.cantidad + EXCLUDED.cantidad""", porTier, porTier.size(),
                    (ps, e) -> {
                        ps.setString(1, e.getKey().tier());
                        ps.setString(2, e.getKey().rol());
                        ps.setString(3, e.getKey().metrica());
                        ps.setDouble(4, e.getValue().suma());
                        ps.setLong(5, e.getValue().cantidad());
                    });
        }
        List<Map.Entry<SumasDePartida.ClaveRol, SumasDePartida.Suma>> porRol = List.copyOf(sumas.porRol().entrySet());
        if (!porRol.isEmpty()) {
            plantilla.batchUpdate("""
                    INSERT INTO benchmark_rol (rol_codigo, metrica_codigo, suma, cantidad)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (rol_codigo, metrica_codigo) DO UPDATE
                       SET suma = benchmark_rol.suma + EXCLUDED.suma,
                           cantidad = benchmark_rol.cantidad + EXCLUDED.cantidad""", porRol, porRol.size(),
                    (ps, e) -> {
                        ps.setString(1, e.getKey().rol());
                        ps.setString(2, e.getKey().metrica());
                        ps.setDouble(3, e.getValue().suma());
                        ps.setLong(4, e.getValue().cantidad());
                    });
        }
    }

    Optional<Benchmark> deTier(Tier tier, Rol rol, Metrica metrica) {
        return jdbc.sql("""
                        SELECT suma, cantidad FROM benchmark_tier_rol
                         WHERE tier_codigo = :tier AND rol_codigo = :rol AND metrica_codigo = :metrica""")
                .param("tier", tier.name()).param("rol", rol.name()).param("metrica", metrica.name())
                .query((rs, n) -> new Benchmark(rs.getDouble("suma") / rs.getLong("cantidad"), rs.getLong("cantidad"), false))
                .optional();
    }

    /** Clave de un promedio por tier, Rol y Métrica. */
    record ClaveTierRol(Tier tier, Rol rol, Metrica metrica) {
    }

    /** Clave de un promedio global por Rol y Métrica. */
    record ClaveRolMetrica(Rol rol, Metrica metrica) {
    }

    /** Todos los promedios por tier (tabla chica: tiers x Roles x Métricas). Filas con códigos desconocidos o sin muestras se omiten. */
    Map<ClaveTierRol, Benchmark> todosDeTier() {
        Map<ClaveTierRol, Benchmark> mapa = new HashMap<>();
        jdbc.sql("SELECT tier_codigo, rol_codigo, metrica_codigo, suma, cantidad FROM benchmark_tier_rol WHERE cantidad > 0")
                .query((rs, n) -> {
                    Optional<Tier> tier = Tier.deCodigo(rs.getString("tier_codigo"));
                    Optional<Rol> rol = enumDe(Rol.class, rs.getString("rol_codigo"));
                    Optional<Metrica> metrica = enumDe(Metrica.class, rs.getString("metrica_codigo"));
                    if (tier.isPresent() && rol.isPresent() && metrica.isPresent()) {
                        mapa.put(new ClaveTierRol(tier.get(), rol.get(), metrica.get()),
                                new Benchmark(rs.getDouble("suma") / rs.getLong("cantidad"), rs.getLong("cantidad"), false));
                    }
                    return null;
                }).list();
        return mapa;
    }

    /** Todos los promedios globales por Rol. */
    Map<ClaveRolMetrica, Benchmark> todosDeRol() {
        Map<ClaveRolMetrica, Benchmark> mapa = new HashMap<>();
        jdbc.sql("SELECT rol_codigo, metrica_codigo, suma, cantidad FROM benchmark_rol WHERE cantidad > 0")
                .query((rs, n) -> {
                    Optional<Rol> rol = enumDe(Rol.class, rs.getString("rol_codigo"));
                    Optional<Metrica> metrica = enumDe(Metrica.class, rs.getString("metrica_codigo"));
                    if (rol.isPresent() && metrica.isPresent()) {
                        mapa.put(new ClaveRolMetrica(rol.get(), metrica.get()),
                                new Benchmark(rs.getDouble("suma") / rs.getLong("cantidad"), rs.getLong("cantidad"), true));
                    }
                    return null;
                }).list();
        return mapa;
    }

    private static <E extends Enum<E>> Optional<E> enumDe(Class<E> tipo, String codigo) {
        for (E e : tipo.getEnumConstants()) {
            if (e.name().equals(codigo)) {
                return Optional.of(e);
            }
        }
        return Optional.empty();
    }

    Optional<Benchmark> deRol(Rol rol, Metrica metrica) {
        return jdbc.sql("SELECT suma, cantidad FROM benchmark_rol WHERE rol_codigo = :rol AND metrica_codigo = :metrica")
                .param("rol", rol.name()).param("metrica", metrica.name())
                .query((rs, n) -> new Benchmark(rs.getDouble("suma") / rs.getLong("cantidad"), rs.getLong("cantidad"), true))
                .optional();
    }

    /** Partidas aún sin acumular, en orden de id (keyset): para el backfill. */
    long contarPendientes() {
        return jdbc.sql("SELECT count(*) FROM partida p WHERE NOT EXISTS (SELECT 1 FROM benchmark_partida b WHERE b.partida_id = p.id)")
                .query(Long.class).single();
    }

    List<Long> pendientes(long despuesDe, int limite) {
        return jdbc.sql("""
                        SELECT p.id FROM partida p
                         WHERE p.id > :desde AND NOT EXISTS (SELECT 1 FROM benchmark_partida b WHERE b.partida_id = p.id)
                         ORDER BY p.id LIMIT :limite""")
                .param("desde", despuesDe).param("limite", limite).query(Long.class).list();
    }
}
