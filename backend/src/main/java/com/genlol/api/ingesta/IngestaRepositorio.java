package com.genlol.api.ingesta;

import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Acceso a la base para la ingesta. Todo con parámetros y upserts idempotentes. */
@Repository
class IngestaRepositorio {

    record PerfilGuardado(long id, Instant ultimaActualizacion) {
    }

    record PerfilParaActualizar(long id, String puuid, String regionCodigo, Instant ultimaActualizacion) {
    }

    private final JdbcClient jdbc;

    IngestaRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<PerfilGuardado> perfilPorPuuid(String puuid) {
        return jdbc.sql("SELECT id, ultima_actualizacion FROM perfil WHERE puuid = :puuid")
                .param("puuid", puuid)
                .query((rs, n) -> new PerfilGuardado(rs.getLong("id"),
                        rs.getTimestamp("ultima_actualizacion") == null ? null
                                : rs.getTimestamp("ultima_actualizacion").toInstant()))
                .optional();
    }

    /** Crea el Perfil buscado o actualiza su Riot ID y región (pueden cambiar; el PUUID no). */
    long guardarPerfilBuscado(String puuid, String region, String nombre, String etiqueta) {
        return jdbc.sql("""
                        INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta)
                        VALUES (:puuid, :region, :nombre, :etiqueta)
                        ON CONFLICT (puuid) DO UPDATE
                           SET region_codigo = EXCLUDED.region_codigo,
                               nombre_juego = EXCLUDED.nombre_juego,
                               etiqueta = EXCLUDED.etiqueta
                        RETURNING id""")
                .param("puuid", puuid).param("region", region).param("nombre", nombre).param("etiqueta", etiqueta)
                .query(Long.class).single();
    }

    /** Registra una Actualización exitosa (hora de la base) y arranca el cooldown. */
    Instant marcarActualizado(long perfilId, Duration cooldown) {
        return jdbc.sql("""
                        UPDATE perfil
                           SET ultima_actualizacion = now(),
                               actualizable_desde = now() + make_interval(secs => :cooldown)
                         WHERE id = :id
                        RETURNING actualizable_desde""")
                .param("cooldown", cooldown.toSeconds()).param("id", perfilId)
                .query(Timestamp.class).single().toInstant();
    }

    /**
     * Perfil por Riot ID y región, sin distinguir mayúsculas. Un Riot ID viejo puede haber quedado
     * en más de un Perfil (cuentas renombradas): gana el actualizado más recientemente.
     */
    Optional<PerfilParaActualizar> perfilPorRiotId(String region, String nombre, String etiqueta) {
        return jdbc.sql("""
                        SELECT id, puuid, region_codigo, ultima_actualizacion FROM perfil
                         WHERE region_codigo = :region AND lower(nombre_juego) = lower(:nombre)
                           AND lower(etiqueta) = lower(:etiqueta)
                         ORDER BY ultima_actualizacion DESC NULLS LAST, id DESC
                         LIMIT 1""")
                .param("region", region).param("nombre", nombre).param("etiqueta", etiqueta)
                .query((rs, n) -> new PerfilParaActualizar(rs.getLong("id"), rs.getString("puuid"),
                        rs.getString("region_codigo"),
                        rs.getTimestamp("ultima_actualizacion") == null ? null
                                : rs.getTimestamp("ultima_actualizacion").toInstant()))
                .optional();
    }

    /**
     * Reserva la Actualización de forma atómica: solo una petición pasa mientras el cooldown no
     * venció (el borde exacto ya permite). Mientras dura la importación, el Perfil queda reservado.
     *
     * @return true si esta petición ganó la reserva
     */
    boolean reservarActualizacion(long perfilId, Duration reserva) {
        return jdbc.sql("""
                        UPDATE perfil SET actualizable_desde = now() + make_interval(secs => :reserva)
                         WHERE id = :id AND (actualizable_desde IS NULL OR actualizable_desde <= now())""")
                .param("reserva", reserva.toSeconds()).param("id", perfilId).update() == 1;
    }

    /** Segundos que faltan para poder actualizar (al menos 1). */
    long segundosParaActualizar(long perfilId) {
        return jdbc.sql("""
                        SELECT GREATEST(CEIL(EXTRACT(EPOCH FROM actualizable_desde - now())), 1)::bigint
                          FROM perfil WHERE id = :id""")
                .param("id", perfilId).query(Long.class).optional().orElse(1L);
    }

    /** Tras un fallo: cooldown corto desde ahora, para no martillar a Riot. */
    void aplicarCooldownDeFallo(long perfilId, Duration cooldown) {
        jdbc.sql("UPDATE perfil SET actualizable_desde = now() + make_interval(secs => :cooldown) WHERE id = :id")
                .param("cooldown", cooldown.toSeconds()).param("id", perfilId).update();
    }

    /** Inicio de la Partida más nueva guardada del Perfil. */
    Optional<Instant> inicioUltimaPartida(long perfilId) {
        return jdbc.sql("""
                        SELECT max(p.inicio) FROM partida p JOIN participante x ON x.partida_id = p.id
                         WHERE x.perfil_id = :id""")
                .param("id", perfilId).query(Timestamp.class).optional().map(Timestamp::toInstant);
    }

    Set<String> partidasGuardadas(List<String> riotIds) {
        if (riotIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.sql("SELECT riot_id FROM partida WHERE riot_id IN (:ids)")
                .param("ids", riotIds).query(String.class).list());
    }

    /**
     * Guarda la Partida con todos sus Participantes. Debe llamarse dentro de una transacción.
     *
     * @return false si ya estaba guardada (otra importación la guardó antes)
     */
    boolean guardarPartida(PartidaImportada p) {
        // Colas que el catálogo no conoce: se agregan como no evaluables.
        jdbc.sql("""
                        INSERT INTO cola (id, nombre, evaluable, jugadores)
                        VALUES (:id, :nombre, false, NULL) ON CONFLICT (id) DO NOTHING""")
                .param("id", p.colaId()).param("nombre", "Cola " + p.colaId()).update();

        Optional<Long> partidaId = jdbc.sql("""
                        INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego, es_remake)
                        VALUES (:riotId, :region, :cola, :inicio, :duracion, :version, :remake)
                        ON CONFLICT (riot_id) DO NOTHING
                        RETURNING id""")
                .param("riotId", p.riotId()).param("region", p.regionCodigo()).param("cola", p.colaId())
                .param("inicio", Timestamp.from(p.inicio())).param("duracion", p.duracionSegundos())
                .param("version", p.versionJuego()).param("remake", p.esRemake())
                .query(Long.class).optional();
        if (partidaId.isEmpty()) {
            return false;
        }

        // Perfiles en orden de PUUID: dos importaciones que comparten jugadores toman los locks en
        // el mismo orden y no se bloquean mutuamente (deadlock).
        Map<String, Long> perfiles = new HashMap<>();
        p.jugadores().stream().sorted(Comparator.comparing(PartidaImportada.Jugador::puuid))
                .forEach(j -> perfiles.put(j.puuid(), idDePerfil(j, p.regionCodigo())));

        for (PartidaImportada.Jugador j : p.jugadores()) {
            long perfilId = perfiles.get(j.puuid());
            jdbc.sql("""
                            INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, abandono,
                                segundo_salida, asesinatos, muertes, asistencias, cs, oro, dano_campeones,
                                puntaje_vision, dano_objetivos, torres, dragones, barones)
                            VALUES (:partida, :perfil, :equipo, :rol, :campeon, :gano, :abandono, :salida, :k, :d, :a,
                                :cs, :oro, :dano, :vision, :objetivos, :torres, :dragones, :barones)""")
                    .param("partida", partidaId.get()).param("perfil", perfilId).param("equipo", j.equipo())
                    .param("rol", j.rol()).param("campeon", j.campeonId()).param("gano", j.gano())
                    .param("abandono", j.abandono()).param("salida", j.segundoSalida())
                    .param("k", j.asesinatos()).param("d", j.muertes()).param("a", j.asistencias())
                    .param("cs", j.cs()).param("oro", j.oro()).param("dano", j.danoCampeones())
                    .param("vision", j.puntajeVision()).param("objetivos", j.danoObjetivos())
                    .param("torres", j.torres()).param("dragones", j.dragones()).param("barones", j.barones())
                    .update();
        }
        return true;
    }

    /**
     * Id del Perfil de otro Participante. Si no existe se crea con lo que trae la Partida; si existe
     * no se pisan sus datos (la Partida puede ser vieja y su Riot ID estar desactualizado). El
     * {@code DO UPDATE} sin cambios hace que siempre devuelva el id, también si otra transacción
     * lo creó mientras tanto (con {@code DO NOTHING} no devolvería nada). Toca una columna que no
     * es clave para tomar el lock más liviano (no choca con las FK de otras transacciones).
     */
    private long idDePerfil(PartidaImportada.Jugador j, String region) {
        return jdbc.sql("""
                        INSERT INTO perfil (puuid, region_codigo, nombre_juego, etiqueta)
                        VALUES (:puuid, :region, :nombre, :etiqueta)
                        ON CONFLICT (puuid) DO UPDATE SET region_codigo = perfil.region_codigo
                        RETURNING id""")
                .param("puuid", j.puuid()).param("region", region).param("nombre", j.nombreJuego())
                .param("etiqueta", j.etiqueta())
                .query(Long.class).single();
    }
}
