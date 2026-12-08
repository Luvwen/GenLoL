package com.genlol.api.ingesta;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Optional;

import javax.sql.DataSource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Base del backfill de ítems, runas y hechizos (KAN-60). Solo agrega lo que falta: INSERT … ON
 * CONFLICT DO NOTHING en participante_item y UPDATE con COALESCE en las columnas del Participante.
 * Nunca borra ni pisa un dato existente.
 */
@Repository
class BackfillItemsRepositorio {

    /** Partida sin ítems todavía no revisada por el backfill. */
    record Pendiente(long id, String riotId, String region) {
    }

    /** Clave del bloqueo de Postgres que impide dos corridas a la vez ("KAN60"). */
    static final long CLAVE_BLOQUEO = 0x4B414E3630L;

    /** Partidas sin ninguna fila de ítems, de cualquier Participante. */
    private static final String SIN_ITEMS = """
            NOT EXISTS (SELECT 1 FROM participante x JOIN participante_item i ON i.participante_id = x.id
                         WHERE x.partida_id = p.id)""";

    private final JdbcClient jdbc;
    private final DataSource dataSource;
    private final IngestaRepositorio ingesta;

    BackfillItemsRepositorio(JdbcClient jdbc, DataSource dataSource, IngestaRepositorio ingesta) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
        this.ingesta = ingesta;
    }

    /** Lo que falta procesar: sin ítems y sin revisar. Es la consulta de solo lectura del criterio. */
    long contarPendientes() {
        return jdbc.sql("SELECT count(*) FROM partida p WHERE p.items_revisados_en IS NULL AND " + SIN_ITEMS)
                .query(Long.class).single();
    }

    /**
     * Métrica "Partidas sin ítems": las que se ven vacías en el Historial. No cuenta los Remakes
     * (pueden terminar sin ítems de verdad) ni las que el backfill ya revisó y Riot no tenía.
     */
    long contarSinItems() {
        return jdbc.sql("SELECT count(*) FROM partida p WHERE NOT p.es_remake AND p.items_revisados_en IS NULL AND "
                + SIN_ITEMS).query(Long.class).single();
    }

    /** Siguiente tanda en orden de id (keyset): al reanudar, las ya revisadas no vuelven. */
    List<Pendiente> pendientes(long despuesDe, int limite) {
        return jdbc.sql("SELECT p.id, p.riot_id, p.region_codigo FROM partida p"
                        + " WHERE p.items_revisados_en IS NULL AND p.id > :desde AND " + SIN_ITEMS
                        + " ORDER BY p.id LIMIT :limite")
                .param("desde", despuesDe).param("limite", limite)
                .query((rs, n) -> new Pendiente(rs.getLong("id"), rs.getString("riot_id"), rs.getString("region_codigo")))
                .list();
    }

    /**
     * Completa el equipamiento de cada Participante guardado (por PUUID) y marca la Partida como
     * revisada. Debe llamarse dentro de una transacción (una por Partida). Si ningún PUUID de Riot
     * coincide con un Participante guardado, no se completa nada y la Partida <b>no</b> se marca: sigue
     * pendiente y sigue contando en la métrica.
     *
     * @return cuántos Participantes se encontraron y completaron
     */
    int completar(long partidaId, PartidaImportada partida) {
        int completados = 0;
        for (PartidaImportada.Jugador j : partida.jugadores()) {
            Optional<Long> participante = jdbc.sql("""
                            SELECT x.id FROM participante x JOIN perfil f ON f.id = x.perfil_id
                             WHERE x.partida_id = :partida AND f.puuid = :puuid""")
                    .param("partida", partidaId).param("puuid", j.puuid()).query(Long.class).optional();
            if (participante.isEmpty()) {
                continue;
            }
            Equipamiento eq = j.equipamiento();
            jdbc.sql("""
                            UPDATE participante
                               SET hechizo1 = COALESCE(hechizo1, :hechizo1),
                                   hechizo2 = COALESCE(hechizo2, :hechizo2),
                                   runa_principal = COALESCE(runa_principal, :runa),
                                   estilo_secundario = COALESCE(estilo_secundario, :estilo),
                                   nivel_campeon = COALESCE(nivel_campeon, :nivel)
                             WHERE id = :id""")
                    .param("hechizo1", eq.hechizo1(), Types.INTEGER).param("hechizo2", eq.hechizo2(), Types.INTEGER)
                    .param("runa", eq.runaPrincipal(), Types.INTEGER).param("estilo", eq.estiloSecundario(), Types.INTEGER)
                    .param("nivel", eq.nivelCampeon(), Types.SMALLINT).param("id", participante.get())
                    .update();
            ingesta.guardarItems(participante.get(), eq);
            completados++;
        }
        if (completados > 0) {
            marcarRevisada(partidaId);
        }
        return completados;
    }

    /** Partida revisada: completada, o sin datos en Riot (404 o respuesta inválida). No vuelve a pedirse. */
    void marcarRevisada(long partidaId) {
        jdbc.sql("UPDATE partida SET items_revisados_en = now() WHERE id = :id AND items_revisados_en IS NULL")
                .param("id", partidaId).update();
    }

    /**
     * Bloqueo de sesión de Postgres contra dos corridas simultáneas. Se queda con una conexión del
     * pool mientras dura la corrida; al cerrarlo, la suelta.
     *
     * @return vacío si otra corrida ya lo tiene
     */
    Optional<Bloqueo> bloquear() {
        try {
            Connection conexion = dataSource.getConnection();
            try (PreparedStatement st = conexion.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
                st.setLong(1, CLAVE_BLOQUEO);
                try (ResultSet rs = st.executeQuery()) {
                    if (rs.next() && rs.getBoolean(1)) {
                        return Optional.of(new Bloqueo(conexion));
                    }
                }
            }
            conexion.close();
            return Optional.empty();
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo tomar el bloqueo del backfill", e);
        }
    }

    /** Bloqueo tomado; {@link #close()} lo suelta y devuelve la conexión al pool. */
    static final class Bloqueo implements AutoCloseable {
        private final Connection conexion;

        private Bloqueo(Connection conexion) {
            this.conexion = conexion;
        }

        @Override
        public void close() {
            try (conexion; PreparedStatement st = conexion.prepareStatement("SELECT pg_advisory_unlock(?)")) {
                st.setLong(1, CLAVE_BLOQUEO);
                st.execute();
            } catch (SQLException e) {
                // Al cerrar la conexión Postgres también lo suelta.
            }
        }
    }
}
