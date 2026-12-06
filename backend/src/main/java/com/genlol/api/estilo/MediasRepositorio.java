package com.genlol.api.estilo;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Tabla de medias por personaje, Rol y rasgo ({@code rasgo_media}, V9) y los valores de un Participante. */
@Repository
class MediasRepositorio {

    /** Las lecturas son por clave: si tardan más que esto, algo anda mal y se corta. */
    private static final int TIMEOUT_LECTURA_SEGUNDOS = 2;

    /** Une las 7 columnas en filas (rasgo, valor). Nombres fijos del enum, sin datos de afuera. */
    private static final String VALORES = Arrays.stream(Rasgo.values())
            .map(r -> "('" + r.name() + "', x." + r.columna() + ")")
            .collect(Collectors.joining(", "));

    private final JdbcClient jdbc;
    private final JdbcClient lectura;

    MediasRepositorio(JdbcClient jdbc, JdbcTemplate plantilla) {
        this.jdbc = jdbc;
        JdbcTemplate conTimeout = new JdbcTemplate(plantilla.getDataSource());
        conTimeout.setQueryTimeout(TIMEOUT_LECTURA_SEGUNDOS);
        this.lectura = JdbcClient.create(conTimeout);
    }

    /**
     * Suma los valores de los Participantes de una Partida recién guardada a la tabla de medias. Corre
     * en la transacción de quien guarda la Partida. Solo cuentan colas evaluables, sin Remake ni
     * Abandono, con Rol y con valor. Upsert atómico (suma + cantidad); el orden fijo de las filas
     * reduce los deadlocks entre importaciones simultáneas. Las lecturas no se bloquean (MVCC).
     */
    int acumular(long partidaId) {
        return jdbc.sql("""
                        INSERT INTO rasgo_media (campeon_id, rol_codigo, rasgo_codigo, suma, cantidad)
                        SELECT x.campeon_id, x.rol, v.rasgo, sum(v.valor), count(*)
                          FROM participante x
                          JOIN partida p ON p.id = x.partida_id
                          JOIN cola c ON c.id = p.cola_id
                         CROSS JOIN LATERAL (VALUES %s) AS v (rasgo, valor)
                         WHERE x.partida_id = :partida AND c.evaluable AND NOT p.es_remake AND NOT x.abandono
                           AND x.rol IS NOT NULL AND v.valor IS NOT NULL
                         GROUP BY x.campeon_id, x.rol, v.rasgo
                         ORDER BY x.campeon_id, x.rol, v.rasgo
                        ON CONFLICT (campeon_id, rol_codigo, rasgo_codigo) DO UPDATE
                           SET suma = rasgo_media.suma + EXCLUDED.suma,
                               cantidad = rasgo_media.cantidad + EXCLUDED.cantidad""".formatted(VALORES))
                .param("partida", partidaId)
                .update();
    }

    /** Lo que hace falta para clasificar a un Participante. */
    record Participante(int campeonId, String rol, boolean clasificable, Map<Rasgo, Double> valores) {
    }

    Optional<Participante> participante(String partidaRiotId, String puuid) {
        String columnas = Arrays.stream(Rasgo.values()).map(r -> "x." + r.columna()).collect(Collectors.joining(", "));
        return lectura.sql("""
                        SELECT x.campeon_id, x.rol, (c.evaluable AND NOT p.es_remake AND NOT x.abandono) AS clasificable,
                               %s
                          FROM participante x
                          JOIN partida p ON p.id = x.partida_id
                          JOIN cola c ON c.id = p.cola_id
                          JOIN perfil f ON f.id = x.perfil_id
                         WHERE p.riot_id = :partida AND f.puuid = :puuid""".formatted(columnas))
                .param("partida", partidaRiotId).param("puuid", puuid)
                .query((rs, n) -> {
                    Map<Rasgo, Double> valores = new EnumMap<>(Rasgo.class);
                    for (Rasgo r : Rasgo.values()) {
                        double v = rs.getDouble(r.columna());
                        if (!rs.wasNull()) {
                            valores.put(r, v);
                        }
                    }
                    return new Participante(rs.getInt("campeon_id"), rs.getString("rol"),
                            rs.getBoolean("clasificable"), valores);
                })
                .optional();
    }

    Map<Rasgo, Clasificador.Media> medias(int campeonId, String rol) {
        Map<Rasgo, Clasificador.Media> medias = new EnumMap<>(Rasgo.class);
        lectura.sql("SELECT rasgo_codigo, suma, cantidad FROM rasgo_media WHERE campeon_id = :campeon AND rol_codigo = :rol")
                .param("campeon", campeonId).param("rol", rol)
                .query((rs, n) -> {
                    medias.put(Rasgo.valueOf(rs.getString("rasgo_codigo")),
                            new Clasificador.Media(rs.getDouble("suma"), rs.getLong("cantidad")));
                    return null;
                })
                .list();
        return medias;
    }
}
