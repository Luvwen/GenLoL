package com.genlol.api.lectura;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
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
        return historial(perfilId, paginado, FiltrosHistorial.NINGUNO);
    }

    /**
     * Página del historial con filtros (KAN-46). Son 4 consultas fijas por página, sea cual sea su
     * tamaño (filas, ítems, participantes y pares para los duos): sin N+1.
     */
    Respuestas.Pagina<Respuestas.PartidaResumen> historial(long perfilId, Paginado paginado, FiltrosHistorial filtros) {
        record Fila(long participanteId, long partidaId, Respuestas.PartidaResumen base, int cs, int killsEquipo) {
        }
        var consulta = jdbc.sql("""
                        SELECT x.id AS participante_id, p.id AS partida_id, p.riot_id, p.inicio, p.duracion_segundos,
                               p.es_remake, c.id AS cola_id, c.nombre AS cola, c.evaluable, x.campeon_id, x.rol, x.gano,
                               x.abandono, x.asesinatos, x.muertes, x.asistencias, x.cs, x.dano_campeones, x.hechizo1,
                               x.hechizo2, x.runa_principal, x.estilo_secundario, x.nivel_campeon, x.dano_recibido, x.centinelas_colocadas,
                               x.centinelas_destruidas, x.centinelas_control, x.nivel_invocador, e.nota, e.puesto,
                               e.participante_id IS NOT NULL AS evaluado,
                               (SELECT sum(t.asesinatos) FROM participante t
                                 WHERE t.partida_id = x.partida_id AND t.equipo = x.equipo) AS kills_equipo,
                        """ + MARCADA + """
                         AS marcada
                          FROM participante x JOIN partida p ON p.id = x.partida_id JOIN cola c ON c.id = p.cola_id
                          LEFT JOIN evaluacion e ON e.participante_id = x.id AND e.formula_version_id = (
                        """ + VersionDeLectura.SQL + """
                        )
                         WHERE x.perfil_id = :perfil
                        """ + (filtros.cola() == null ? "" : " AND p.cola_id = :cola\n")
                        + (filtros.campeon() == null ? "" : " AND x.campeon_id = :campeon\n")
                        + (filtros.rol() == null ? "" : " AND x.rol = :rol\n") + """
                         ORDER BY p.inicio DESC, p.id DESC
                         LIMIT :limite OFFSET :desde""")
                .param("perfil", perfilId).param("limite", paginado.tamano() + 1).param("desde", paginado.desde());
        if (filtros.cola() != null) {
            consulta = consulta.param("cola", filtros.cola());
        }
        if (filtros.campeon() != null) {
            consulta = consulta.param("campeon", filtros.campeon());
        }
        if (filtros.rol() != null) {
            consulta = consulta.param("rol", filtros.rol());
        }
        List<Fila> filas = consulta.query((rs, n) -> new Fila(rs.getLong("participante_id"), rs.getLong("partida_id"),
                new Respuestas.PartidaResumen(rs.getString("riot_id"), cola(rs), instante(rs, "inicio"),
                        rs.getInt("duracion_segundos"), rs.getInt("campeon_id"), rs.getString("rol"), rs.getBoolean("gano"),
                        rs.getInt("asesinatos"), rs.getInt("muertes"), rs.getInt("asistencias"), rs.getBigDecimal("nota"),
                        (Integer) rs.getObject("puesto"), estado(rs), rs.getBoolean("marcada"), List.of(),
                        (Integer) rs.getObject("hechizo1"), (Integer) rs.getObject("hechizo2"),
                        (Integer) rs.getObject("runa_principal"), (Integer) rs.getObject("estilo_secundario"),
                        entero(rs, "nivel_campeon"), null, null, rs.getInt("dano_campeones"), List.of()),
                rs.getInt("cs"), rs.getInt("kills_equipo")))
                .list();
        boolean hayMas = filas.size() > paginado.tamano();
        List<Fila> pagina = hayMas ? filas.subList(0, paginado.tamano()) : filas;
        if (pagina.isEmpty()) {
            return new Respuestas.Pagina<>(List.of(), paginado.pagina(), paginado.tamano(), false);
        }

        Map<Long, List<Respuestas.ParticipanteResumen>> participantes = participantesConDuo(
                pagina.stream().map(Fila::partidaId).toList());
        Map<Long, Integer[]> items = new HashMap<>();
        jdbc.sql("SELECT participante_id, slot, item_id FROM participante_item WHERE participante_id IN (:ids)")
                .param("ids", pagina.stream().map(Fila::participanteId).toList())
                .query(rs -> {
                    items.computeIfAbsent(rs.getLong("participante_id"), k -> new Integer[SLOTS_ITEMS])
                            [rs.getInt("slot")] = rs.getInt("item_id");
                });

        List<Respuestas.PartidaResumen> resumenes = pagina.stream().map(f -> {
            Respuestas.PartidaResumen b = f.base();
            return new Respuestas.PartidaResumen(b.id(), b.cola(), b.inicio(), b.duracionSegundos(), b.campeonId(),
                    b.rol(), b.gano(), b.asesinatos(), b.muertes(), b.asistencias(), b.nota(), b.puesto(), b.estado(),
                    b.marcada(), Collections.unmodifiableList(Arrays.asList(
                            items.getOrDefault(f.participanteId(), new Integer[SLOTS_ITEMS]))),
                    b.hechizo1(), b.hechizo2(), b.runaPrincipal(), b.estiloSecundario(), b.nivelCampeon(),
                    CalculosFila.csPorMinuto(f.cs(), b.duracionSegundos()),
                    CalculosFila.participacionKills(b.asesinatos(), b.asistencias(), f.killsEquipo()), b.dano(),
                    participantes.getOrDefault(f.partidaId(), List.of()));
        }).toList();
        return new Respuestas.Pagina<>(resumenes, paginado.pagina(), paginado.tamano(), hayMas);
    }

    /** Slots de ítems de un Participante (0-5 ítems, 6 baratija). */
    private static final int SLOTS_ITEMS = 7;

    /**
     * Los jugadores de esas Partidas, por equipo y en el orden de Riot, con su duo probable. Los
     * pares se cuentan solo para los compañeros de equipo de estas Partidas (no sobre toda la base),
     * en una sola consulta agrupada; solo vuelven los que llegan al mínimo.
     */
    private Map<Long, List<Respuestas.ParticipanteResumen>> participantesConDuo(List<Long> partidas) {
        record Jugador(Duos.Jugador clave, Respuestas.ParticipanteResumen datos) {
        }
        List<Jugador> jugadores = jdbc.sql("""
                        SELECT x.partida_id, x.perfil_id, x.equipo, x.campeon_id, o.nombre_juego, o.etiqueta
                          FROM participante x JOIN perfil o ON o.id = x.perfil_id
                         WHERE x.partida_id IN (:partidas)
                         ORDER BY x.partida_id, x.equipo, x.id""")
                .param("partidas", partidas)
                .query((rs, n) -> new Jugador(
                        new Duos.Jugador(rs.getLong("partida_id"), rs.getLong("perfil_id"), rs.getInt("equipo")),
                        new Respuestas.ParticipanteResumen(rs.getInt("campeon_id"), rs.getInt("equipo"),
                                rs.getString("nombre_juego"), rs.getString("etiqueta"), false)))
                .list();
        Map<Duos.Par, Integer> juntos = paresJuntos(partidas);
        var duos = Duos.marcar(jugadores.stream().map(Jugador::clave).toList(), juntos);
        Map<Long, List<Respuestas.ParticipanteResumen>> porPartida = new LinkedHashMap<>();
        for (Jugador j : jugadores) {
            Respuestas.ParticipanteResumen d = j.datos();
            porPartida.computeIfAbsent(j.clave().partida(), k -> new ArrayList<>()).add(duos.contains(j.clave())
                    ? new Respuestas.ParticipanteResumen(d.campeonId(), d.equipo(), d.nombre(), d.etiqueta(), true) : d);
        }
        porPartida.replaceAll((k, v) -> List.copyOf(v));
        return porPartida;
    }

    /**
     * Partidas juntos, en el mismo equipo, de los compañeros de equipo de esas Partidas: una sola
     * consulta agrupada; solo vuelven los pares que llegan al mínimo de duo.
     */
    private Map<Duos.Par, Integer> paresJuntos(List<Long> partidas) {
        Map<Duos.Par, Integer> juntos = new HashMap<>();
        jdbc.sql("""
                        WITH pares AS (
                            SELECT DISTINCT a.perfil_id AS menor, b.perfil_id AS mayor
                              FROM participante a
                              JOIN participante b ON b.partida_id = a.partida_id AND b.equipo = a.equipo
                                                 AND b.perfil_id > a.perfil_id
                             WHERE a.partida_id IN (:partidas))
                        SELECT pares.menor, pares.mayor, count(*) AS juntos
                          FROM pares
                          JOIN participante x ON x.perfil_id = pares.menor
                          JOIN participante y ON y.partida_id = x.partida_id AND y.perfil_id = pares.mayor
                                             AND y.equipo = x.equipo
                         GROUP BY pares.menor, pares.mayor
                        HAVING count(*) >= :minimo""")
                .param("partidas", partidas).param("minimo", Duos.MINIMO_PARTIDAS_JUNTOS)
                .query(rs -> {
                    juntos.put(new Duos.Par(rs.getLong("menor"), rs.getLong("mayor")), rs.getInt("juntos"));
                });
        return juntos;
    }

    private static Integer entero(ResultSet rs, String columna) throws SQLException {
        Object valor = rs.getObject(columna);
        return valor == null ? null : ((Number) valor).intValue();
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
                    c.versionJuego(), c.remake(), c.marcada(), c.versionFormula(),
                    EquiposPartida.armar(participantes, objetivos(c.id())), participantes), List.copyOf(ids));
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
        Map<Long, Integer[]> items = itemsDePartida(partidaId);
        Map<Long, Respuestas.Build> builds = buildsDePartida(partidaId);
        List<Duos.Jugador> claves = new ArrayList<>();
        List<Respuestas.Participante> leidos = jdbc.sql("""
                        SELECT x.id, x.perfil_id, f.nombre_juego, f.etiqueta, x.equipo, x.rol, x.campeon_id, x.gano,
                               x.abandono, x.asesinatos, x.muertes, x.asistencias, x.cs, x.oro, x.dano_campeones,
                               x.puntaje_vision, x.dano_objetivos, x.hechizo1, x.hechizo2, x.runa_principal,
                               x.estilo_secundario, x.nivel_campeon, x.dano_recibido, x.centinelas_colocadas,
                               x.centinelas_destruidas, x.centinelas_control, x.nivel_invocador, e.nota, e.puesto,
                               e.participante_id IS NOT NULL AS evaluado, p.es_remake, c.evaluable
                          FROM participante x JOIN perfil f ON f.id = x.perfil_id
                          JOIN partida p ON p.id = x.partida_id JOIN cola c ON c.id = p.cola_id
                          LEFT JOIN evaluacion e ON e.participante_id = x.id AND e.formula_version_id = (
                        """ + VersionDeLectura.SQL + """
                        )
                         WHERE x.partida_id = :partida
                         ORDER BY e.puesto NULLS LAST, x.equipo, x.id""")
                .param("partida", partidaId)
                .query((rs, n) -> {
                    long id = rs.getLong("id");
                    ids.add(id);
                    claves.add(new Duos.Jugador(partidaId, rs.getLong("perfil_id"), rs.getInt("equipo")));
                    return new Respuestas.Participante(rs.getString("nombre_juego"), rs.getString("etiqueta"),
                        rs.getInt("equipo"), rs.getString("rol"), rs.getInt("campeon_id"), rs.getBoolean("gano"),
                        rs.getBoolean("abandono"), rs.getInt("asesinatos"), rs.getInt("muertes"),
                        rs.getInt("asistencias"), rs.getInt("cs"), rs.getInt("oro"), rs.getInt("dano_campeones"),
                        rs.getInt("puntaje_vision"), rs.getInt("dano_objetivos"), rs.getBigDecimal("nota"),
                        (Integer) rs.getObject("puesto"), estado(rs),
                        List.copyOf(desglose.getOrDefault(id, List.of())), null,
                        slots(items.get(id)), (Integer) rs.getObject("hechizo1"), (Integer) rs.getObject("hechizo2"),
                        (Integer) rs.getObject("runa_principal"), (Integer) rs.getObject("estilo_secundario"),
                        entero(rs, "nivel_campeon"), false, builds.get(id),
                        entero(rs, "dano_recibido"), entero(rs, "centinelas_colocadas"),
                        entero(rs, "centinelas_destruidas"), entero(rs, "centinelas_control"),
                        entero(rs, "nivel_invocador"));
                })
                .list();
        var duos = Duos.marcar(claves, paresJuntos(List.of(partidaId)));
        List<Respuestas.Participante> conDuo = new ArrayList<>();
        for (int i = 0; i < leidos.size(); i++) {
            conDuo.add(leidos.get(i).conDuo(duos.contains(claves.get(i))));
        }
        return List.copyOf(conDuo);
    }

    /** Ítems de todos los Participantes de una Partida, por id de Participante. */
    private Map<Long, Integer[]> itemsDePartida(long partidaId) {
        Map<Long, Integer[]> items = new HashMap<>();
        jdbc.sql("""
                        SELECT i.participante_id, i.slot, i.item_id
                          FROM participante_item i JOIN participante x ON x.id = i.participante_id
                         WHERE x.partida_id = :partida""")
                .param("partida", partidaId)
                .query(rs -> {
                    items.computeIfAbsent(rs.getLong("participante_id"), k -> new Integer[SLOTS_ITEMS])
                            [rs.getInt("slot")] = rs.getInt("item_id");
                });
        return items;
    }

    /** Build de los Participantes de una Partida que la tienen, por id de Participante (KAN-69). */
    private Map<Long, Respuestas.Build> buildsDePartida(long partidaId) {
        Map<Long, Respuestas.Build> builds = new HashMap<>();
        jdbc.sql("""
                        SELECT b.participante_id, b.estilo_principal, b.runas_principales, b.runas_secundarias, b.fragmentos,
                               b.habilidades, b.evento_segundos, b.evento_items, b.evento_ventas
                          FROM participante_build b JOIN participante x ON x.id = b.participante_id
                         WHERE x.partida_id = :partida""")
                .param("partida", partidaId)
                .query(rs -> {
                    builds.put(rs.getLong("participante_id"), new Respuestas.Build(entero(rs, "estilo_principal"),
                            enteros(rs, "runas_principales"), enteros(rs, "runas_secundarias"), enteros(rs, "fragmentos"),
                            compras(rs), enteros(rs, "habilidades")));
                });
        return builds;
    }

    private static List<Respuestas.EventoItem> compras(ResultSet rs) throws SQLException {
        List<Integer> segundos = enteros(rs, "evento_segundos");
        List<Integer> items = enteros(rs, "evento_items");
        if (segundos == null || items == null) {
            return null;
        }
        Object[] ventas = (Object[]) rs.getArray("evento_ventas").getArray();
        List<Respuestas.EventoItem> compras = new ArrayList<>(segundos.size());
        for (int i = 0; i < segundos.size(); i++) {
            compras.add(new Respuestas.EventoItem(segundos.get(i), items.get(i), (Boolean) ventas[i]));
        }
        return List.copyOf(compras);
    }

    /** Array de enteros de cualquier tamaño (smallint o integer), o null si la columna es nula. */
    private static List<Integer> enteros(ResultSet rs, String columna) throws SQLException {
        java.sql.Array valores = rs.getArray(columna);
        return valores == null ? null
                : Arrays.stream((Object[]) valores.getArray()).map(v -> ((Number) v).intValue()).toList();
    }

    /** Siete slots, null = vacío (también en Partidas anteriores a KAN-45). */
    private static List<Integer> slots(Integer[] items) {
        return Collections.unmodifiableList(Arrays.asList(items == null ? new Integer[SLOTS_ITEMS] : items));
    }

    /** Objetivos guardados de cada equipo de la Partida (vacío en Partidas anteriores a KAN-45). */
    private Map<Integer, EquiposPartida.Objetivos> objetivos(long partidaId) {
        Map<Integer, EquiposPartida.Objetivos> objetivos = new HashMap<>();
        jdbc.sql("SELECT equipo, torres, inhibidores, dragones, heraldos, barones FROM equipo_partida WHERE partida_id = :partida")
                .param("partida", partidaId)
                .query(rs -> {
                    objetivos.put(rs.getInt("equipo"), new EquiposPartida.Objetivos(entero(rs, "torres"),
                            entero(rs, "inhibidores"), entero(rs, "dragones"), entero(rs, "heraldos"), entero(rs, "barones")));
                });
        return objetivos;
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

    /**
     * Campeones más jugados en la temporada en curso (sin Remakes), con el filtro de cola si viene.
     * K/D/A y CS son promedios por Partida; el CS/min sale del total sobre la duración total, nulo si
     * la duración suma 0 (KAN-57).
     */
    List<Respuestas.ResumenCampeon> campeones(long perfilId, Integer cola) {
        var consulta = jdbc.sql("""
                        SELECT x.campeon_id, count(*) AS partidas, count(*) FILTER (WHERE x.gano) AS victorias,
                               round(100.0 * count(*) FILTER (WHERE x.gano) / count(*), 1) AS winrate,
                               round((sum(x.asesinatos) + sum(x.asistencias))::numeric / GREATEST(sum(x.muertes), 1), 2) AS kda,
                               round(avg(e.nota), 2) AS nota,
                               round(avg(x.asesinatos), 1) AS asesinatos, round(avg(x.muertes), 1) AS muertes,
                               round(avg(x.asistencias), 1) AS asistencias,
                               round(avg(x.cs), 1) AS cs,
                               round(sum(x.cs) * 60.0 / NULLIF(sum(p.duracion_segundos), 0), 1) AS cs_por_min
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
                rs.getInt("victorias"), rs.getBigDecimal("winrate"), rs.getBigDecimal("kda"), rs.getBigDecimal("nota"),
                rs.getBigDecimal("asesinatos"), rs.getBigDecimal("muertes"), rs.getBigDecimal("asistencias"),
                rs.getBigDecimal("cs"), rs.getBigDecimal("cs_por_min")))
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
