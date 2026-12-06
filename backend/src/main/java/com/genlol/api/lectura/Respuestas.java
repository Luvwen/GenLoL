package com.genlol.api.lectura;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Contrato de la API de lectura. Solo lo que muestra el frontend: sin PUUID ni ids internos; las
 * Partidas se identifican con su id de Riot (p. ej. {@code LA2_123}).
 */
final class Respuestas {

    private Respuestas() {
    }

    record Cola(int id, String nombre, boolean evaluable) {
    }

    record Pagina<T>(List<T> items, int pagina, int tamano, boolean hayMas) {
    }

    /** Una fila del historial: solo Nota y Puesto, sin Desglose. */
    record PartidaResumen(String id, Cola cola, Instant inicio, int duracionSegundos, int campeonId, String rol,
            boolean gano, int asesinatos, int muertes, int asistencias, BigDecimal nota, Integer puesto,
            EstadoNota estado, boolean marcada) {
    }

    record Perfil(String nombre, String etiqueta, String region, Instant ultimaActualizacion,
            Instant proximaActualizacion, Pagina<PartidaResumen> historial) {
    }

    record MetricaDesglose(String metrica, BigDecimal valor, BigDecimal referencia) {
    }

    record Participante(String nombre, String etiqueta, int equipo, String rol, int campeonId, boolean gano,
            boolean abandono, int asesinatos, int muertes, int asistencias, int cs, int oro, int danoCampeones,
            int puntajeVision, int danoObjetivos, BigDecimal nota, Integer puesto, EstadoNota estado,
            List<MetricaDesglose> desglose) {
    }

    /** Detalle de una Partida: todos los Participantes, con Nota, Puesto y Desglose de la versión de lectura. */
    record Partida(String id, Cola cola, Instant inicio, int duracionSegundos, String versionJuego, boolean remake,
            boolean marcada, String versionFormula, List<Participante> participantes) {
    }
}
