package com.genlol.api.estilo;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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
     * Abandono, con Rol y con valor. Upsert atómico (suma + cantidad). Las lecturas no se bloquean (MVCC).
     *
     * <p>Orden de locks: el {@code ORDER BY} hace que Postgres inserte (y bloquee) las filas siempre en
     * el mismo orden de clave, así dos importaciones que tocan las mismas medias se esperan en vez de
     * trabarse. El estándar SQL no lo garantiza, pero el ejecutor de Postgres inserta en el orden en que
     * el SELECT entrega las filas. {@code RasgosIT.acumularEnParaleloSobreLasMismasMediasNoSeTrabaYSumaTodo}
     * verifica que acumulaciones simultáneas sobre las mismas medias no se traban ni pierden sumas.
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

    /** Personaje y Rol: la clave de las medias. */
    record Clave(int campeonId, String rol) {
    }

    /** Valores de estilo y si cuenta para clasificar; une partida, cola y Participante. */
    private static final String PARTICIPANTES = """
            SELECT x.id, x.campeon_id, x.rol, p.inicio,
                   (c.evaluable AND NOT p.es_remake AND NOT x.abandono) AS clasificable, %s
              FROM participante x
              JOIN partida p ON p.id = x.partida_id
              JOIN cola c ON c.id = p.cola_id""".formatted(
            Arrays.stream(Rasgo.values()).map(r -> "x." + r.columna()).collect(Collectors.joining(", ")));

    Optional<Participante> participante(String partidaRiotId, String puuid) {
        return lectura.sql(PARTICIPANTES + """

                          JOIN perfil f ON f.id = x.perfil_id
                         WHERE p.riot_id = :partida AND f.puuid = :puuid""")
                .param("partida", partidaRiotId).param("puuid", puuid)
                .query((rs, n) -> participante(rs))
                .optional();
    }

    /** Los Participantes de una Partida en una sola consulta, por id interno de Participante. */
    Map<Long, Participante> participantesDePartida(long partidaId) {
        Map<Long, Participante> salida = new LinkedHashMap<>();
        lectura.sql(PARTICIPANTES + " WHERE x.partida_id = :partida")
                .param("partida", partidaId)
                .query((rs, n) -> salida.put(rs.getLong("id"), participante(rs)))
                .list();
        return salida;
    }

    /**
     * Todas las Partidas de un Perfil con un personaje en la temporada en curso (sin temporada vigente,
     * ninguna), solo de las colas dadas, sin Remake ni Abandono, con Rol y con algún valor de rasgo (las
     * anteriores a V8 no tienen). Sin tope ni elección de Rol. Una consulta, acotada al Perfil y al
     * personaje por el índice {@code participante_perfil_campeon_idx} (V10). La condición de temporada es
     * la de {@code LecturaRepositorio.TEMPORADA_EN_CURSO}.
     */
    List<Participante> delPersonajeEnLaTemporada(long perfilId, int campeonId, Collection<Integer> colas) {
        return lectura.sql("""
                        %s
                          JOIN temporada t ON t.inicio <= now() AND (t.fin IS NULL OR t.fin > now())
                                          AND p.inicio >= t.inicio
                         WHERE x.perfil_id = :perfil AND x.campeon_id = :campeon AND x.rol IS NOT NULL
                           AND p.cola_id IN (:colas) AND NOT p.es_remake AND NOT x.abandono
                           AND COALESCE(%s) IS NOT NULL
                         ORDER BY p.inicio DESC, x.id DESC""".formatted(PARTICIPANTES, ALGUN_VALOR))
                .param("perfil", perfilId).param("campeon", campeonId).param("colas", colas)
                .query((rs, n) -> participante(rs))
                .list();
    }

    /** Las medias de un personaje en todos sus Roles, en una sola consulta, por Rol. */
    Map<String, Map<Rasgo, Clasificador.Media>> mediasDelPersonaje(int campeonId) {
        Map<String, Map<Rasgo, Clasificador.Media>> medias = new HashMap<>();
        lectura.sql("SELECT rol_codigo, rasgo_codigo, suma, cantidad FROM rasgo_media WHERE campeon_id = :campeon")
                .param("campeon", campeonId)
                .query((rs, n) -> medias.computeIfAbsent(rs.getString("rol_codigo"), k -> new EnumMap<>(Rasgo.class))
                        .put(Rasgo.valueOf(rs.getString("rasgo_codigo")), media(rs)))
                .list();
        return medias;
    }

    /** Columnas de todos los rasgos, para pedir que al menos una tenga valor. */
    private static final String ALGUN_VALOR =
            Arrays.stream(Rasgo.values()).map(r -> "x." + r.columna()).collect(Collectors.joining(", "));

    private static Participante participante(ResultSet rs) throws SQLException {
        Map<Rasgo, Double> valores = new EnumMap<>(Rasgo.class);
        for (Rasgo r : Rasgo.values()) {
            double v = rs.getDouble(r.columna());
            if (!rs.wasNull()) {
                valores.put(r, v);
            }
        }
        return new Participante(rs.getInt("campeon_id"), rs.getString("rol"),
                rs.getBoolean("clasificable"), valores);
    }

    Map<Rasgo, Clasificador.Media> medias(int campeonId, String rol) {
        Map<Rasgo, Clasificador.Media> medias = new EnumMap<>(Rasgo.class);
        lectura.sql("SELECT rasgo_codigo, suma, cantidad FROM rasgo_media WHERE campeon_id = :campeon AND rol_codigo = :rol")
                .param("campeon", campeonId).param("rol", rol)
                .query((rs, n) -> medias.put(Rasgo.valueOf(rs.getString("rasgo_codigo")), media(rs)))
                .list();
        return medias;
    }

    /**
     * Las medias de los pares personaje y Rol de los Participantes clasificables de una Partida, en
     * una sola consulta (como mucho 10 pares × 7 rasgos) en vez de una por Participante.
     */
    Map<Clave, Map<Rasgo, Clasificador.Media>> mediasDePartida(long partidaId) {
        Map<Clave, Map<Rasgo, Clasificador.Media>> medias = new HashMap<>();
        lectura.sql("""
                        SELECT m.campeon_id, m.rol_codigo, m.rasgo_codigo, m.suma, m.cantidad
                          FROM rasgo_media m
                         WHERE (m.campeon_id, m.rol_codigo) IN (
                               SELECT x.campeon_id, x.rol
                                 FROM participante x
                                 JOIN partida p ON p.id = x.partida_id
                                 JOIN cola c ON c.id = p.cola_id
                                WHERE x.partida_id = :partida AND x.rol IS NOT NULL
                                  AND c.evaluable AND NOT p.es_remake AND NOT x.abandono)""")
                .param("partida", partidaId)
                .query((rs, n) -> medias
                        .computeIfAbsent(new Clave(rs.getInt("campeon_id"), rs.getString("rol_codigo")),
                                k -> new EnumMap<>(Rasgo.class))
                        .put(Rasgo.valueOf(rs.getString("rasgo_codigo")), media(rs)))
                .list();
        return medias;
    }

    private static Clasificador.Media media(ResultSet rs) throws SQLException {
        return new Clasificador.Media(rs.getDouble("suma"), rs.getLong("cantidad"));
    }
}
