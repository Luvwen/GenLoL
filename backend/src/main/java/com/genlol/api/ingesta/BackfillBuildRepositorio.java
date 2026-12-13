package com.genlol.api.ingesta;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Base del backfill de la build (KAN-69). Solo agrega lo que falta en participante_build: nunca borra
 * ni pisa un dato existente.
 */
@Repository
class BackfillBuildRepositorio {

    private final JdbcClient jdbc;
    private final IngestaRepositorio ingesta;

    BackfillBuildRepositorio(JdbcClient jdbc, IngestaRepositorio ingesta) {
        this.jdbc = jdbc;
        this.ingesta = ingesta;
    }

    /** Partidas sin orden de compra y sin revisar: las anteriores a KAN-69 y las que se importaron sin él. */
    long contarPendientes() {
        return jdbc.sql("SELECT count(*) FROM partida WHERE build_revisada_en IS NULL").query(Long.class).single();
    }

    /** Siguiente tanda en orden de id (keyset): al reanudar, las ya revisadas no vuelven. */
    List<BackfillItemsRepositorio.Pendiente> pendientes(long despuesDe, int limite) {
        return jdbc.sql("""
                        SELECT id, riot_id, region_codigo FROM partida
                         WHERE build_revisada_en IS NULL AND id > :desde ORDER BY id LIMIT :limite""")
                .param("desde", despuesDe).param("limite", limite)
                .query((rs, n) -> new BackfillItemsRepositorio.Pendiente(rs.getLong("id"), rs.getString("riot_id"),
                        rs.getString("region_codigo")))
                .list();
    }

    /**
     * Completa la build de cada Participante guardado (por PUUID) y marca la Partida como revisada.
     * Debe llamarse dentro de una transacción (una por Partida). Si ningún PUUID de Riot coincide con un
     * Participante guardado, no completa nada y la Partida <b>no</b> se marca.
     *
     * @return cuántos Participantes se encontraron
     */
    int completar(long partidaId, PartidaImportada partida) {
        Map<String, Long> porPuuid = new HashMap<>();
        jdbc.sql("SELECT x.id, f.puuid FROM participante x JOIN perfil f ON f.id = x.perfil_id WHERE x.partida_id = :partida")
                .param("partida", partidaId)
                .query(rs -> {
                    porPuuid.put(rs.getString("puuid"), rs.getLong("id"));
                });
        int completados = 0;
        for (PartidaImportada.Jugador j : partida.jugadores()) {
            Long participante = porPuuid.get(j.puuid());
            if (participante != null) {
                ingesta.guardarBuild(participante, j.equipamiento().runas(), partida.ordenes().get(j.puuid()));
                completados++;
            }
        }
        if (completados > 0) {
            marcarRevisada(partidaId);
        }
        return completados;
    }

    void marcarRevisada(long partidaId) {
        ingesta.marcarBuildRevisada(partidaId);
    }
}
