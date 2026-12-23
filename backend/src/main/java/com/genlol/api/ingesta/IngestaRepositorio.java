package com.genlol.api.ingesta;

import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Acceso a la base para la ingesta. Todo con parámetros y upserts idempotentes. */
@Repository
class IngestaRepositorio {

    record PerfilGuardado(long id, String region, Instant ultimaActualizacion) {
    }

    record PerfilParaActualizar(long id, String puuid) {
    }

    private final JdbcClient jdbc;

    IngestaRepositorio(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<PerfilGuardado> perfilPorPuuid(String puuid) {
        return jdbc.sql("SELECT id, region_codigo, ultima_actualizacion FROM perfil WHERE puuid = :puuid")
                .param("puuid", puuid)
                .query((rs, n) -> new PerfilGuardado(rs.getLong("id"), rs.getString("region_codigo"),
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

    /**
     * Refresca solo el Riot ID de un Perfil ya importado. La región no se toca: la pide quien busca
     * y no prueba nada (Account-v1 es global), así que una búsqueda con otra región no puede
     * mudar el Perfil.
     */
    void actualizarRiotId(long perfilId, String nombre, String etiqueta) {
        jdbc.sql("UPDATE perfil SET nombre_juego = :nombre, etiqueta = :etiqueta WHERE id = :id")
                .param("nombre", nombre).param("etiqueta", etiqueta).param("id", perfilId).update();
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
     * Perfil ya importado (con última Actualización) por Riot ID y región, sin distinguir
     * mayúsculas. Los Perfiles que solo aparecen como Participantes o cuya importación inicial se
     * cortó no cuentan: se completan buscándolos (KAN-13), que valida la cuenta en Riot. Un Riot ID
     * viejo puede haber quedado en más de un Perfil (cuentas renombradas): gana el más reciente.
     */
    Optional<PerfilParaActualizar> perfilPorRiotId(String region, String nombre, String etiqueta) {
        return jdbc.sql("""
                        SELECT id, puuid FROM perfil
                         WHERE region_codigo = :region AND lower(nombre_juego) = lower(:nombre)
                           AND lower(etiqueta) = lower(:etiqueta) AND ultima_actualizacion IS NOT NULL
                         ORDER BY ultima_actualizacion DESC, id DESC
                         LIMIT 1""")
                .param("region", region).param("nombre", nombre).param("etiqueta", etiqueta)
                .query((rs, n) -> new PerfilParaActualizar(rs.getLong("id"), rs.getString("puuid")))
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

    /**
     * Reserva la consulta de ícono y nivel a Summoner-v4 (KAN-56): gana si nunca se consultó o si ya
     * pasó la ventana. Se marca antes de llamar, así un fallo de Riot tampoco se repite enseguida.
     *
     * @return true si esta petición puede consultar
     */
    boolean reservarConsultaInvocador(long perfilId, Duration ventana) {
        return jdbc.sql("""
                        UPDATE perfil SET invocador_consultado_en = now()
                         WHERE id = :id
                           AND (invocador_consultado_en IS NULL
                                OR invocador_consultado_en <= now() - make_interval(secs => :ventana))""")
                .param("ventana", ventana.toSeconds()).param("id", perfilId).update() == 1;
    }

    /** Guarda ícono y nivel; un valor nulo (faltante o fuera de rango) no pisa el guardado. */
    void guardarInvocador(long perfilId, Integer iconoId, Integer nivel) {
        jdbc.sql("""
                        UPDATE perfil
                           SET icono_id = COALESCE(:icono, icono_id),
                               nivel_invocador = COALESCE(:nivel, nivel_invocador)
                         WHERE id = :id""")
                .param("icono", iconoId, Types.INTEGER).param("nivel", nivel, Types.INTEGER).param("id", perfilId)
                .update();
    }

    /** Segundos que faltan para poder actualizar (al menos 1). */
    long segundosParaActualizar(long perfilId) {
        return jdbc.sql("""
                        SELECT GREATEST(CEIL(EXTRACT(EPOCH FROM actualizable_desde - now())), 1)::bigint
                          FROM perfil WHERE id = :id""")
                .param("id", perfilId).query(Long.class).optional().orElse(1L);
    }

    /** Fija el cooldown desde ahora: corto tras un fallo, cero para devolver una reserva. */
    void fijarCooldown(long perfilId, Duration cooldown) {
        jdbc.sql("UPDATE perfil SET actualizable_desde = now() + make_interval(secs => :cooldown) WHERE id = :id")
                .param("cooldown", cooldown.toSeconds()).param("id", perfilId).update();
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
     * @return el id de la Partida si es nueva; vacío si ya estaba guardada (otra importación la
     *         guardó antes)
     */
    Optional<Long> guardarPartida(PartidaImportada p) {
        // Colas que el catálogo no conoce: se agregan como no evaluables.
        jdbc.sql("""
                        INSERT INTO cola (id, nombre, evaluable, jugadores)
                        VALUES (:id, :nombre, false, NULL) ON CONFLICT (id) DO NOTHING""")
                .param("id", p.colaId()).param("nombre", "Cola " + p.colaId()).update();

        Optional<Long> partidaId = jdbc.sql("""
                        INSERT INTO partida (riot_id, region_codigo, cola_id, inicio, duracion_segundos, version_juego, es_remake,
                            baneos)
                        VALUES (:riotId, :region, :cola, :inicio, :duracion, :version, :remake,
                            CAST(:baneos AS integer[]))
                        ON CONFLICT (riot_id) DO NOTHING
                        RETURNING id""")
                .param("riotId", p.riotId()).param("region", p.regionCodigo()).param("cola", p.colaId())
                .param("inicio", Timestamp.from(p.inicio())).param("duracion", p.duracionSegundos())
                .param("version", p.versionJuego()).param("remake", p.esRemake())
                .param("baneos", arreglo(p.baneos()), Types.VARCHAR)
                .query(Long.class).optional();
        if (partidaId.isEmpty()) {
            return Optional.empty();
        }

        // Perfiles en orden de PUUID: dos importaciones que comparten jugadores toman los locks en
        // el mismo orden y no se bloquean mutuamente (deadlock).
        Map<String, Long> perfiles = new HashMap<>();
        p.jugadores().stream().sorted(Comparator.comparing(PartidaImportada.Jugador::puuid))
                .forEach(j -> perfiles.put(j.puuid(), idDePerfil(j, p.regionCodigo())));

        for (PartidaImportada.Jugador j : p.jugadores()) {
            long perfilId = perfiles.get(j.puuid());
            Equipamiento eq = j.equipamiento();
            long participanteId = jdbc.sql("""
                            INSERT INTO participante (partida_id, perfil_id, equipo, rol, campeon_id, gano, abandono,
                                segundo_salida, asesinatos, muertes, asistencias, cs, oro, dano_campeones,
                                puntaje_vision, dano_objetivos, torres, dragones, barones, rasgo_cs_10,
                                rasgo_presion_temprana, rasgo_vision_colocada, rasgo_vision_negada,
                                rasgo_participacion_kills, rasgo_kills_bajo_torre, rasgo_muertes,
                                hechizo1, hechizo2, runa_principal, estilo_secundario, nivel_campeon,
                                dano_recibido, centinelas_colocadas, centinelas_destruidas, centinelas_control,
                                nivel_invocador)
                            VALUES (:partida, :perfil, :equipo, :rol, :campeon, :gano, :abandono, :salida, :k, :d, :a,
                                :cs, :oro, :dano, :vision, :objetivos, :torres, :dragones, :barones, :cs10,
                                :presion, :visionColocada, :visionNegada, :kp, :bajoTorre, :muertesMin,
                                :hechizo1, :hechizo2, :runa, :estilo, :nivelCampeon,
                                :danoRecibido, :colocadas, :destruidas, :control, :nivelInvocador)
                            RETURNING id""")
                    .param("partida", partidaId.get()).param("perfil", perfilId).param("equipo", j.equipo())
                    .param("rol", j.rol()).param("campeon", j.campeonId()).param("gano", j.gano())
                    .param("abandono", j.abandono()).param("salida", j.segundoSalida())
                    .param("k", j.asesinatos()).param("d", j.muertes()).param("a", j.asistencias())
                    .param("cs", j.cs()).param("oro", j.oro()).param("dano", j.danoCampeones())
                    .param("vision", j.puntajeVision()).param("objetivos", j.danoObjetivos())
                    .param("torres", j.torres()).param("dragones", j.dragones()).param("barones", j.barones())
                    .param("cs10", j.estilo().cs10(), Types.DOUBLE)
                    .param("presion", j.estilo().presionTemprana(), Types.DOUBLE)
                    .param("visionColocada", j.estilo().visionColocada(), Types.DOUBLE)
                    .param("visionNegada", j.estilo().visionNegada(), Types.DOUBLE)
                    .param("kp", j.estilo().participacionKills(), Types.DOUBLE)
                    .param("bajoTorre", j.estilo().killsBajoTorre(), Types.DOUBLE)
                    .param("muertesMin", j.estilo().muertes(), Types.DOUBLE)
                    .param("hechizo1", eq.hechizo1(), Types.INTEGER).param("hechizo2", eq.hechizo2(), Types.INTEGER)
                    .param("runa", eq.runaPrincipal(), Types.INTEGER).param("estilo", eq.estiloSecundario(), Types.INTEGER)
                    .param("nivelCampeon", eq.nivelCampeon(), Types.SMALLINT)
                    .param("danoRecibido", j.equipos().danoRecibido(), Types.INTEGER)
                    .param("colocadas", j.equipos().centinelasColocadas(), Types.SMALLINT)
                    .param("destruidas", j.equipos().centinelasDestruidas(), Types.SMALLINT)
                    .param("control", j.equipos().centinelasControl(), Types.SMALLINT)
                    .param("nivelInvocador", j.equipos().nivelInvocador(), Types.SMALLINT)
                    .query(Long.class).single();
            guardarItems(participanteId, eq);
            guardarBuild(participanteId, eq.runas(), p.ordenes().get(j.puuid()));
        }
        if (!p.ordenes().isEmpty()) {
            marcarBuildRevisada(partidaId.get());
        }
        for (ObjetivosEquipo e : p.equipos()) {
            jdbc.sql("""
                            INSERT INTO equipo_partida (partida_id, equipo, torres, inhibidores, dragones, heraldos, barones)
                            VALUES (:partida, :equipo, :torres, :inhibidores, :dragones, :heraldos, :barones)""")
                    .param("partida", partidaId.get()).param("equipo", e.equipo())
                    .param("torres", e.torres(), Types.SMALLINT).param("inhibidores", e.inhibidores(), Types.SMALLINT)
                    .param("dragones", e.dragones(), Types.SMALLINT).param("heraldos", e.heraldos(), Types.SMALLINT)
                    .param("barones", e.barones(), Types.SMALLINT)
                    .update();
        }
        return partidaId;
    }

    /**
     * Una fila por slot ocupado (los vacíos, null, no se guardan), en un solo INSERT por
     * Participante: menos idas y vueltas a la base. El SQL solo lleva nombres de parámetros fijos.
     * Un slot que ya tiene ítem no se pisa (lo usa también el backfill de KAN-60).
     */
    void guardarItems(long participanteId, Equipamiento eq) {
        StringBuilder valores = new StringBuilder();
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("participante", participanteId);
        for (int slot = 0; slot < eq.items().size(); slot++) {
            Integer item = eq.items().get(slot);
            if (item != null) {
                valores.append(valores.isEmpty() ? "" : ", ").append("(:participante, :s").append(slot)
                        .append(", :i").append(slot).append(')');
                parametros.put("s" + slot, (short) slot);
                parametros.put("i" + slot, item);
            }
        }
        if (!valores.isEmpty()) {
            jdbc.sql("INSERT INTO participante_item (participante_id, slot, item_id) VALUES " + valores
                    + " ON CONFLICT (participante_id, slot) DO NOTHING")
                    .params(parametros).update();
        }
    }

    /**
     * Runas completas, compras y habilidades de un Participante (KAN-69). Solo agrega: si la fila ya
     * existe completa lo que falta y no pisa nada (lo usa también su backfill). Sin ningún dato, no
     * hay fila.
     *
     * @param orden null si no se obtuvo la cronología
     */
    void guardarBuild(long participanteId, Runas runas, OrdenDeBuild orden) {
        List<OrdenDeBuild.EventoItem> compras = orden == null ? null : orden.compras();
        List<Integer> habilidades = orden == null ? null : orden.habilidades();
        if (runas.vacias() && compras == null && habilidades == null) {
            return;
        }
        jdbc.sql("""
                        INSERT INTO participante_build AS b (participante_id, estilo_principal, runas_principales,
                            runas_secundarias, fragmentos, habilidades, evento_segundos, evento_items, evento_ventas)
                        VALUES (:participante, :estilo, CAST(:principales AS integer[]), CAST(:secundarias AS integer[]),
                            CAST(:fragmentos AS integer[]), CAST(:habilidades AS smallint[]),
                            CAST(:segundos AS integer[]), CAST(:items AS integer[]), CAST(:ventas AS boolean[]))
                        ON CONFLICT (participante_id) DO UPDATE
                           SET estilo_principal = COALESCE(b.estilo_principal, EXCLUDED.estilo_principal),
                               runas_principales = COALESCE(b.runas_principales, EXCLUDED.runas_principales),
                               runas_secundarias = COALESCE(b.runas_secundarias, EXCLUDED.runas_secundarias),
                               fragmentos = COALESCE(b.fragmentos, EXCLUDED.fragmentos),
                               habilidades = COALESCE(b.habilidades, EXCLUDED.habilidades),
                               evento_segundos = COALESCE(b.evento_segundos, EXCLUDED.evento_segundos),
                               evento_items = COALESCE(b.evento_items, EXCLUDED.evento_items),
                               evento_ventas = COALESCE(b.evento_ventas, EXCLUDED.evento_ventas)""")
                .param("participante", participanteId).param("estilo", runas.estiloPrincipal(), Types.INTEGER)
                .param("principales", arreglo(runas.principales()), Types.VARCHAR)
                .param("secundarias", arreglo(runas.secundarias()), Types.VARCHAR)
                .param("fragmentos", arreglo(runas.fragmentos()), Types.VARCHAR)
                .param("habilidades", arreglo(habilidades), Types.VARCHAR)
                .param("segundos", arreglo(compras, OrdenDeBuild.EventoItem::segundo), Types.VARCHAR)
                .param("items", arreglo(compras, OrdenDeBuild.EventoItem::itemId), Types.VARCHAR)
                .param("ventas", arreglo(compras, OrdenDeBuild.EventoItem::venta), Types.VARCHAR)
                .update();
    }

    /** La cronología ya se obtuvo (o el backfill comprobó que Riot no la tiene): no vuelve a pedirse. */
    void marcarBuildRevisada(long partidaId) {
        jdbc.sql("UPDATE partida SET build_revisada_en = now() WHERE id = :id AND build_revisada_en IS NULL")
                .param("id", partidaId).update();
    }

    private static String arreglo(List<Integer> valores) {
        return arreglo(valores, v -> v);
    }

    /** Literal de array de Postgres. Solo para números y booleanos: no escapa texto. */
    private static <T> String arreglo(List<T> valores, Function<T, Object> campo) {
        return valores == null ? null
                : valores.stream().map(v -> String.valueOf(campo.apply(v))).collect(Collectors.joining(",", "{", "}"));
    }

    /**
     * Registra el rango de un Perfil en una cola, solo si cambió algo (tier, división, LP, victorias
     * o derrotas) respecto de su último registro en esa cola. Las búsquedas y Actualizaciones del
     * mismo Perfil no corren en paralelo (cooldown y deduplicación por PUUID).
     *
     * @return true si insertó un registro nuevo
     */
    boolean registrarRango(long perfilId, RangoImportado r) {
        return jdbc.sql("""
                        INSERT INTO rango_registro (perfil_id, cola_id, tier_codigo, division, lp, victorias, derrotas)
                        SELECT :perfil, :cola, :tier, :division, :lp, :victorias, :derrotas
                         WHERE NOT EXISTS (
                               SELECT 1 FROM (SELECT tier_codigo, division, lp, victorias, derrotas FROM rango_registro
                                               WHERE perfil_id = :perfil AND cola_id = :cola
                                               ORDER BY registrado_en DESC, id DESC LIMIT 1) ultimo
                                WHERE ultimo.tier_codigo = :tier AND ultimo.division IS NOT DISTINCT FROM :division
                                  AND ultimo.lp = :lp AND ultimo.victorias = :victorias
                                  AND ultimo.derrotas = :derrotas)""")
                .param("perfil", perfilId).param("cola", r.colaId()).param("tier", r.tier())
                .param("division", r.division(), Types.VARCHAR).param("lp", r.lp())
                .param("victorias", r.victorias()).param("derrotas", r.derrotas())
                .update() == 1;
    }

    /** Un Participante de una Partida guardada, con lo necesario para pedir su rango (KAN-79). */
    record ParticipanteDePartida(int posicion, long perfilId, String puuid, String nombre, String etiqueta,
            String region, Integer nivelInvocador) {
    }

    /**
     * Participantes de la Partida guardada con ese id de Riot, por id guardado (posición 0 a 9); vacío si
     * no existe. Los PUUID salen siempre de la base, nunca de la petición.
     */
    List<ParticipanteDePartida> participantesDePartida(String riotId) {
        return jdbc.sql("""
                        SELECT (row_number() OVER (ORDER BY x.id) - 1) AS posicion, x.perfil_id, f.puuid, f.nombre_juego, f.etiqueta, p.region_codigo, x.nivel_invocador
                          FROM participante x JOIN perfil f ON f.id = x.perfil_id
                          JOIN partida p ON p.id = x.partida_id
                         WHERE p.riot_id = :riotId
                         ORDER BY x.id""")
                .param("riotId", riotId)
                .query((rs, n) -> new ParticipanteDePartida(rs.getInt("posicion"), rs.getLong("perfil_id"), rs.getString("puuid"),
                        rs.getString("nombre_juego"), rs.getString("etiqueta"), rs.getString("region_codigo"),
                        rs.getObject("nivel_invocador", Integer.class)))
                .list();
    }

    /** Último registro de rango de una cola con su fecha. */
    record RangoGuardado(RangoImportado rango, Instant registradoEn) {
    }

    /** Rango de una cola guardado hace menos de {@code maxima} (el último registro), si lo hay. */
    Optional<RangoGuardado> rangoReciente(long perfilId, int colaId, Duration maxima) {
        return jdbc.sql("""
                        SELECT tier_codigo, division, lp, victorias, derrotas, registrado_en FROM rango_registro
                         WHERE perfil_id = :perfil AND cola_id = :cola
                           AND registrado_en >= now() - make_interval(secs => :maxima)
                         ORDER BY registrado_en DESC, id DESC LIMIT 1""")
                .param("perfil", perfilId).param("cola", colaId).param("maxima", maxima.toSeconds())
                .query((rs, n) -> new RangoGuardado(new RangoImportado(colaId, rs.getString("tier_codigo"),
                        rs.getString("division"), rs.getInt("lp"), rs.getInt("victorias"), rs.getInt("derrotas")),
                        rs.getTimestamp("registrado_en").toInstant()))
                .optional();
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
