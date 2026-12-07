package com.genlol.api.ingesta;

import java.time.Instant;
import java.util.List;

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
        List<ObjetivosEquipo> equipos) {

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
            /** Ícono y nivel del Perfil en esta Partida; nulos si faltan o están fuera de rango. */
            Integer iconoId,
            Integer nivel,
            /** Ítems, hechizos, runas y nivel de campeón (KAN-45); nulos si faltan. */
            Equipamiento equipamiento) {
    }
}
