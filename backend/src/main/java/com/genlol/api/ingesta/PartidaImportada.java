package com.genlol.api.ingesta;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Una Partida de Riot ya validada y traducida al modelo de GenLoL, lista para guardar. */
record PartidaImportada(
        String riotId,
        String regionCodigo,
        int colaId,
        Instant inicio,
        int duracionSegundos,
        String versionJuego,
        boolean esRemake,
        List<Jugador> jugadores,
        /** Objetivos por equipo (KAN-45); vacía si Riot no los manda. */
        List<ObjetivosEquipo> equipos,
        /** Campeones baneados (KAN-114): nula si no se sabe, vacía si nadie baneó. */
        List<Integer> baneos,
        /** Orden de compra y habilidades por PUUID (KAN-69); vacío si no se obtuvo la cronología. */
        Map<String, OrdenDeBuild> ordenes) {

    PartidaImportada conOrdenes(Map<String, OrdenDeBuild> otros) {
        return new PartidaImportada(riotId, regionCodigo, colaId, inicio, duracionSegundos, versionJuego, esRemake,
                jugadores, equipos, baneos, otros);
    }

    record Jugador(
            String puuid,
            String nombreJuego,
            String etiqueta,
            short equipo,
            String rol,
            int campeonId,
            boolean gano,
            boolean abandono,
            Integer segundoSalida,
            short asesinatos,
            short muertes,
            short asistencias,
            int cs,
            int oro,
            int danoCampeones,
            int puntajeVision,
            int danoObjetivos,
            short torres,
            short dragones,
            short barones,
            EstiloDeJuego estilo,
            /** Ítems, hechizos, nivel de campeón (KAN-45) y runas (KAN-69); nulos si faltan. */
            Equipamiento equipamiento,
            /** Daño recibido, centinelas y nivel de invocador (KAN-79); nulos si faltan. */
            DatosEquipos equipos) {
    }
}
