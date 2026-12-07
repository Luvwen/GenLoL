package com.genlol.api.lectura;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.genlol.api.evaluacion.VersionDeLectura;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Consultas de solo lectura; las Notas siempre con la versión de lectura de la Fórmula. */
@Repository
@Transactional(readOnly = true)
class LecturaRepositorio {

    record PerfilGuardado(long id, String nombre, String etiqueta, String region, Instant ultimaActualizacion,
            Instant proximaActualizacion, Integer iconoId, Integer nivel) {
    }

    private static final String PERFIL = """
            SELECT id, nombre_juego, etiqueta, region_codigo, ultima_actualizacion, actualizable_desde, icono_id,
                   nivel_invocador
              FROM perfil""";

    /** Partida marcada: evaluable, sin Remake y con al menos un Abandono. */
    private static final String MARCADA = """
            (c.evaluable AND NOT p.es_remake
             AND EXISTS (SELECT 1 FROM participante a WHERE a.partida_id = p.id AND a.abandono))""";

    private final JdbcClient jdbc;

    LecturaRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Una Partida leída, con los ids internos que hacen falta para completarla afuera (rasgos de
     * estilo). Los ids nunca salen en la respuesta.
     *
     * @param participantes ids internos de Participante, en el mismo orden que {@code partida.participantes()}
     */
    record PartidaLeida(long id, Respuestas.Partida partida, List<Long> participantes) {
    }

    /** Perfil ya importado, por región y Riot ID sin distinguir mayúsculas. */
    Optional<PerfilGuardado> perfil(String region, String nombre, String etiqueta) {
        return jdbc.sql(PERFIL + " " + """
                         WHERE region_codigo = :region AND lower(nombre_juego) = lower(:nombre)
                           AND lower(etiqueta) = lower(:etiqueta) AND ultima_actualizacion IS NOT NULL
                         ORDER BY ultima_actualizacion DESC, id DESC LIMIT 1""")
                .param("region", region).param("nombre", nombre).param("etiqueta", etiqueta)
                .query(LecturaRepositorio::perfil).optional();
    }

    Optional<PerfilGuardado> perfil(long id) {
        return jdbc.sql(PERFIL + " WHERE id = :id AND ultima_actualizacion IS NOT NULL").param("id", id)
                .query(LecturaRepositorio::perfil).optional();
    }

    Respuestas.Pagina<Respuestas.PartidaResumen> historial(long perfilId, Paginado paginado) {
        List<Respuestas.PartidaResumen> filas = jdbc.sql("""
                        SELECT p.riot_id, p.inicio, p.duracion_segundos, p.es_remake, c.id AS cola_id, c.nombre AS cola,
                               c.evaluable, x.campeon_id, x.rol, x.gano, x.abandono, x.asesinatos, x.muertes,
                               x.asistencias, e.nota, e.puesto, e.participante_id IS NOT NULL AS evaluado,
                        """ + MARCADA + """
                         AS marcada
                          FROM participante x JOIN partida p ON p.id = x.partida_id JOIN cola c ON c.id = p.cola_id
                          LEFT JOIN evaluacion e ON e.participante_id = x.id AND e.formula_version_id = (
                        """ + VersionDeLectura.SQL + """
                        )
                         WHERE x.perfil_id = :perfil
                         ORDER BY p.inicio DESC, p.id DESC
                         LIMIT :limite OFFSET :desde""")
                .param("perfil", perfilId).param("limite", paginado.tamano() + 1).param("desde", paginado.desde())
                .query((rs, n) -> new Respuestas.PartidaResumen(rs.getString("riot_id"), cola(rs),
                        instante(rs, "inicio"), rs.getInt("duracion_segundos"), rs.getInt("campeon_id"),
                        rs.getString("rol"), rs.getBoolean("gano"), rs.getInt("asesinatos"), rs.getInt("muertes"),
                        rs.getInt("asistencias"), rs.getBigDecimal("nota"), (Integer) rs.getObject("puesto"),
                        estado(rs), rs.getBoolean("marcada")))
                .list();
        boolean hayMas = filas.size() > paginado.tamano();
        return new Respuestas.Pagina<>(List.copyOf(hayMas ? filas.subList(0, paginado.tamano()) : filas),
                paginado.pagina(), paginado.tamano(), hayMas);
    }

    /** Detalle sin rasgos de estilo ({@code rasgos} queda null): los completa {@link DetallePartidaService}. */
    Optional<PartidaLeida> partida(String riotId) {
        record Cabecera(long id, Respuestas.Cola cola, Instant inicio, int duracion, String versionJuego,
                boolean remake, boolean marcada, String versionFormula) {
        }
        Optional<Cabecera> cabecera = jdbc.sql("""
                        SELECT p.id, p.inicio, p.duracion_segundos, p.version_juego, p.es_remake, c.id AS cola_id,
                               c.nombre AS cola, c.evaluable,
                        """ + MARCADA + """
                         AS marcada,
                               (SELECT codigo FROM formula_version WHERE id = (
                        """ + VersionDeLectura.SQL + """
                        )) AS version_formula
                          FROM partida p JOIN cola c ON c.id = p.cola_id WHERE p.riot_id = :riotId""")
                .param("riotId", riotId)
                .query((rs, n) -> new Cabecera(rs.getLong("id"), cola(rs), instante(rs, "inicio"),
                        rs.getInt("duracion_segundos"), rs.getString("version_juego"), rs.getBoolean("es_remake"),
                        rs.getBoolean("marcada"), rs.getString("version_formula")))
                .optional();
        return cabecera.map(c -> {
            List<Long> ids = new ArrayList<>();
            List<Respuestas.Participante> participantes = participantes(c.id(), ids);
            return new PartidaLeida(c.id(), new Respuestas.Partida(riotId, c.cola(), c.inicio(), c.duracion(),
                    c.versionJuego(), c.remake(), c.marcada(), c.versionFormula(), participantes), List.copyOf(ids));
        });
    }

    private List<Respuestas.Participante> participantes(long partidaId, List<Long> ids) {
        Map<Long, List<Respuestas.MetricaDesglose>> desglose = new LinkedHashMap<>();
        jdbc.sql("""
                        SELECT d.participante_id, d.metrica_codigo, d.valor, d.referencia
                          FROM desglose d JOIN participante x ON x.id = d.participante_id
                         WHERE x.partida_id = :partida AND d.formula_version_id = (
                        """ + VersionDeLectura.SQL + """
                        )
                         ORDER BY d.participante_id, d.metrica_codigo""")
                .param("partida", partidaId)
                .query((rs, n) -> {
                    desglose.computeIfAbsent(rs.getLong("participante_id"), k -> new ArrayList<>())
                            .add(new Respuestas.MetricaDesglose(rs.getString("metrica_codigo"),
                                    rs.getBigDecimal("valor"), rs.getBigDecimal("referencia")));
                    return null;
                })
                .list();
        return jdbc.sql("""
                        SELECT x.id, f.nombre_juego, f.etiqueta, x.equipo, x.rol, x.campeon_id, x.gano, x.abandono,
                               x.asesinatos, x.muertes, x.asistencias, x.cs, x.oro, x.dano_campeones, x.puntaje_vision,
                               x.dano_objetivos, e.nota, e.puesto, e.participante_id IS NOT NULL AS evaluado,
                               p.es_remake, c.evaluable
                          FROM participante x JOIN perfil f ON f.id = x.perfil_id
                          JOIN partida p ON p.id = x.partida_id JOIN cola c ON c.id = p.cola_id
                          LEFT JOIN evaluacion e ON e.participante_id = x.id AND e.formula_version_id = (
                        """ + VersionDeLectura.SQL + """
                        )
                         WHERE x.partida_id = :partida
                         ORDER BY e.puesto NULLS LAST, x.equipo, x.id""")
                .param("partida", partidaId)
                .query((rs, n) -> {
                    ids.add(rs.getLong("id"));
                    return new Respuestas.Participante(rs.getString("nombre_juego"), rs.getString("etiqueta"),
                        rs.getInt("equipo"), rs.getString("rol"), rs.getInt("campeon_id"), rs.getBoolean("gano"),
                        rs.getBoolean("abandono"), rs.getInt("asesinatos"), rs.getInt("muertes"),
                        rs.getInt("asistencias"), rs.getInt("cs"), rs.getInt("oro"), rs.getInt("dano_campeones"),
                        rs.getInt("puntaje_vision"), rs.getInt("dano_objetivos"), rs.getBigDecimal("nota"),
                        (Integer) rs.getObject("puesto"), estado(rs),
                        List.copyOf(desglose.getOrDefault(rs.getLong("id"), List.of())), null);
                })
                .list();
    }

    private static PerfilGuardado perfil(ResultSet rs, int n) throws SQLException {
        return new PerfilGuardado(rs.getLong("id"), rs.getString("nombre_juego"), rs.getString("etiqueta"),
                rs.getString("region_codigo"), instante(rs, "ultima_actualizacion"), instante(rs, "actualizable_desde"),
                rs.getObject("icono_id", Integer.class), rs.getObject("nivel_invocador", Integer.class));
    }

    /** Partidas de la temporada en curso (sin temporada vigente, ninguna). Se completa con la cola. */
    private static final String TEMPORADA_EN_CURSO = """
            JOIN temporada t ON t.inicio <= now() AND (t.fin IS NULL OR t.fin > now())
                            AND p.inicio >= t.inicio""";

    static final int CAMPEONES_MAXIMO = 20;
    static final int COMPANEROS_MAXIMO = 10;
    static final int COMPANEROS_MINIMO_PARTIDAS = 2;
    static final int FORMA_PARTIDAS = 20;

    /** Forma reciente: las últimas 20 Partidas con Nota (cola evaluable, sin Remake) del Perfil. */
    Respuestas.FormaReciente formaReciente(long perfilId) {
        return jdbc.sql("""
                        SELECT count(*) AS partidas, count(*) FILTER (WHERE gano) AS victorias,
                               round(100.0 * count(*) FILTER (WHERE gano) / NULLIF(count(*), 0), 1) AS winrate,
                               round(avg(nota), 2) AS nota, round(avg(puesto), 2) AS puesto
                          FROM (SELECT x.gano, e.nota, e.puesto
                                  FROM participante x
                                  JOIN partida p ON p.id = x.partida_id
                                  JOIN cola c ON c.id = p.cola_id
                                  JOIN evaluacion e ON e.participante_id = x.id AND e.nota IS NOT NULL
                                   AND e.formula_version_id = (""" + VersionDeLectura.SQL + """
                                   )
                                 WHERE x.perfil_id = :perfil AND c.evaluable AND NOT p.es_remake
                                 ORDER BY p.inicio DESC, p.id DESC
                                 LIMIT :limite) ultimas""")
                .param("perfil", perfilId).param("limite", FORMA_PARTIDAS)
                .query((rs, n) -> new Respuestas.FormaReciente(rs.getInt("partidas"), rs.getInt("victorias"),
                        rs.getBigDecimal("winrate"), rs.getBigDecimal("nota"), rs.getBigDecimal("puesto")))
                .single();
    }

    /** Campeones más jugados en la temporada en curso (sin Remakes), con el filtro de cola si viene. */
    List<Respuestas.ResumenCampeon> campeones(long perfilId, Integer cola) {
        var consulta = jdbc.sql("""
                        SELECT x.campeon_id, count(*) AS partidas, count(*) FILTER (WHERE x.gano) AS victorias,
                               round(100.0 * count(*) FILTER (WHERE x.gano) / count(*), 1) AS winrate,
                               round((sum(x.asesinatos) + sum(x.asistencias))::numeric / GREATEST(sum(x.muertes), 1), 2) AS kda,
                               round(avg(e.nota), 2) AS nota
                          FROM participante x
                          JOIN partida p ON p.id = x.partida_id
                        """ + TEMPORADA_EN_CURSO + """
                          LEFT JOIN evaluacion e ON e.participante_id = x.id AND e.formula_version_id = (
                        """ + VersionDeLectura.SQL + """
                        )
                         WHERE x.perfil_id = :perfil AND NOT p.es_remake
                        """ + (cola == null ? "" : " AND p.cola_id = :cola\n") + """
                         GROUP BY x.campeon_id
                         ORDER BY partidas DESC, victorias DESC, x.campeon_id
                         LIMIT :limite""")
                .param("perfil", perfilId).param("limite", CAMPEONES_MAXIMO);
        if (cola != null) {
            consulta = consulta.param("cola", cola);
        }
        return consulta.query((rs, n) -> new Respuestas.ResumenCampeon(rs.getInt("campeon_id"), rs.getInt("partidas"),
                rs.getInt("victorias"), rs.getBigDecimal("winrate"), rs.getBigDecimal("kda"), rs.getBigDecimal("nota")))
                .list();
    }

    /**
     * "Jugaste con": quienes estuvieron en el mismo equipo al menos 2 Partidas de la temporada en
     * curso (sin Remakes), hasta 10. Solo el Riot ID: nada de PUUID ni ids.
     */
    List<Respuestas.CompaneroFrecuente> jugasteCon(long perfilId, Integer cola) {
        var consulta = jdbc.sql("""
                        SELECT o.nombre_juego, o.etiqueta, count(*) AS partidas, count(*) FILTER (WHERE x.gano) AS victorias,
                               round(100.0 * count(*) FILTER (WHERE x.gano) / count(*), 1) AS winrate
                          FROM participante x
                          JOIN partida p ON p.id = x.partida_id
                        """ + TEMPORADA_EN_CURSO + """
                          JOIN participante y ON y.partida_id = x.partida_id AND y.equipo = x.equipo
                                             AND y.perfil_id <> x.perfil_id
                          JOIN perfil o ON o.id = y.perfil_id
                         WHERE x.perfil_id = :perfil AND NOT p.es_remake
                        """ + (cola == null ? "" : " AND p.cola_id = :cola\n") + """
                         GROUP BY o.id, o.nombre_juego, o.etiqueta
                        HAVING count(*) >= :minimo
                         ORDER BY partidas DESC, victorias DESC, o.nombre_juego, o.id
                         LIMIT :limite""")
                .param("perfil", perfilId).param("minimo", COMPANEROS_MINIMO_PARTIDAS)
                .param("limite", COMPANEROS_MAXIMO);
        if (cola != null) {
            consulta = consulta.param("cola", cola);
        }
        return consulta.query((rs, n) -> new Respuestas.CompaneroFrecuente(rs.getString("nombre_juego"),
                rs.getString("etiqueta"), rs.getInt("partidas"), rs.getInt("victorias"), rs.getBigDecimal("winrate")))
                .list();
    }

    /** Serie de LP de una cola en los últimos {@code dias} días, de la más vieja a la más nueva. */
    List<Respuestas.PuntoLp> serieLp(long perfilId, int cola, int dias) {
        return jdbc.sql("""
                        SELECT registrado_en, tier_codigo, division, lp FROM rango_registro
                         WHERE perfil_id = :perfil AND cola_id = :cola
                           AND registrado_en >= now() - make_interval(days => :dias)
                         ORDER BY registrado_en, id""")
                .param("perfil", perfilId).param("cola", cola).param("dias", dias)
                .query((rs, n) -> new Respuestas.PuntoLp(instante(rs, "registrado_en"), rs.getString("tier_codigo"),
                        rs.getString("division"), rs.getInt("lp")))
                .list();
    }

    /** Rango actual por cola: el último registro dentro de la temporada en curso (sin temporada: ninguno). */
    List<Respuestas.Rango> rangosActuales(long perfilId) {
        return jdbc.sql("""
                        SELECT DISTINCT ON (r.cola_id) r.cola_id, c.nombre AS cola, c.evaluable, r.tier_codigo,
                               r.division, r.lp, r.victorias, r.derrotas, r.registrado_en
                          FROM rango_registro r
                          JOIN cola c ON c.id = r.cola_id
                          JOIN temporada t ON t.inicio <= now() AND (t.fin IS NULL OR t.fin > now())
                         WHERE r.perfil_id = :perfil AND r.registrado_en >= t.inicio
                         ORDER BY r.cola_id, r.registrado_en DESC, r.id DESC""")
                .param("perfil", perfilId)
                .query((rs, n) -> new Respuestas.Rango(cola(rs), rs.getString("tier_codigo"), rs.getString("division"),
                        rs.getInt("lp"), rs.getInt("victorias"), rs.getInt("derrotas"), instante(rs, "registrado_en")))
                .list();
    }

    /**
     * Rango final de cada temporada terminada, por cola: el último registro antes de su fin. Se
     * deriva al leer (no hay columna que lo guarde). Solo temporadas con registros del Perfil.
     */
    List<Respuestas.RangoTemporada> rangosPorTemporada(long perfilId) {
        return jdbc.sql("""
                        SELECT * FROM (
                            SELECT DISTINCT ON (t.codigo, r.cola_id) t.codigo, t.nombre, t.inicio, r.cola_id,
                                   c.nombre AS cola, c.evaluable, r.tier_codigo, r.division, r.lp
                              FROM rango_registro r
                              JOIN cola c ON c.id = r.cola_id
                              JOIN temporada t ON r.registrado_en >= t.inicio AND r.registrado_en < t.fin
                             WHERE r.perfil_id = :perfil AND t.fin <= now()
                             ORDER BY t.codigo, r.cola_id, r.registrado_en DESC, r.id DESC) finales
                         ORDER BY inicio DESC, cola_id""")
                .param("perfil", perfilId)
                .query((rs, n) -> new Respuestas.RangoTemporada(rs.getString("codigo"), rs.getString("nombre"), cola(rs),
                        rs.getString("tier_codigo"), rs.getString("division"), rs.getInt("lp")))
                .list();
    }

    private static Respuestas.Cola cola(ResultSet rs) throws SQLException {
        return new Respuestas.Cola(rs.getInt("cola_id"), rs.getString("cola"), rs.getBoolean("evaluable"));
    }

    private static EstadoNota estado(ResultSet rs) throws SQLException {
        return EstadoNota.de(rs.getBoolean("es_remake"), rs.getBoolean("evaluable"), rs.getBoolean("abandono"),
                rs.getBoolean("evaluado"));
    }

    private static Instant instante(ResultSet rs, String columna) throws SQLException {
        Timestamp valor = rs.getTimestamp(columna);
        return valor == null ? null : valor.toInstant();
    }
}
