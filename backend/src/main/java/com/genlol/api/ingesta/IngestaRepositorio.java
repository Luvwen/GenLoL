package com.genlol.api.ingesta;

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

    void marcarActualizado(long perfilId, Instant cuando) {
        jdbc.sql("UPDATE perfil SET ultima_actualizacion = :cuando WHERE id = :id")
                .param("cuando", Timestamp.from(cuando)).param("id", perfilId).update();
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
