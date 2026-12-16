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

    /**
     * Una fila del historial: Nota y Puesto sin Desglose, más lo de KAN-46. En Partidas anteriores a
     * KAN-45 los ítems vienen todos nulos y hechizos, runas y nivel de campeón nulos.
     *
     * @param items        siete slots (0-5 ítems, 6 baratija); null = slot vacío
     * @param csPorMinuto  nulo si la Partida no tiene duración
     * @param kp           participación en kills en porcentaje (0 a 100); nula si el equipo no hizo kills
     * @param dano         daño a campeones
     * @param participantes los jugadores de la Partida, por equipo, con su duo probable
     */
    record PartidaResumen(String id, Cola cola, Instant inicio, int duracionSegundos, int campeonId, String rol,
            boolean gano, int asesinatos, int muertes, int asistencias, BigDecimal nota, Integer puesto,
            EstadoNota estado, boolean marcada, List<Integer> items, Integer hechizo1, Integer hechizo2,
            Integer runaPrincipal, Integer estiloSecundario, Integer nivelCampeon, BigDecimal csPorMinuto,
            BigDecimal kp, int dano, List<ParticipanteResumen> participantes) {
    }

    /** Un jugador de una Partida del historial: solo su Riot ID, sin PUUID ni rango. */
    record ParticipanteResumen(int campeonId, int equipo, String nombre, String etiqueta, boolean duo) {
    }

    /**
     * @param iconoId     ícono de Summoner-v4 (KAN-56); nulo si no hay dato
     * @param nivel       nivel de invocador de Summoner-v4 (KAN-56); nulo si no hay dato
     * @param rangos      rango actual por cola (último registro de la temporada en curso)
     * @param temporadas  rango final de cada temporada terminada con registros, de la más nueva a la más vieja
     */
    record Perfil(String nombre, String etiqueta, String region, Instant ultimaActualizacion,
            Instant proximaActualizacion, Pagina<PartidaResumen> historial, Integer iconoId, Integer nivel,
            List<Rango> rangos, List<RangoTemporada> temporadas, FormaReciente forma) {
    }

    /**
     * Forma reciente (KAN-40): las últimas 20 Partidas evaluables con Nota (cola evaluable, sin
     * Remake y con Nota en la versión de lectura). Sin ninguna: {@code partidas} 0 y promedios nulos.
     */
    record FormaReciente(int partidas, int victorias, BigDecimal winrate, BigDecimal notaPromedio,
            BigDecimal puestoPromedio) {
    }

    /** Resúmenes de la temporada en curso, con el filtro de cola pedido. */
    record Resumen(List<ResumenCampeon> campeones, List<CompaneroFrecuente> jugasteCon) {
    }

    /**
     * {@code winrate} en porcentaje (0 a 100); {@code notaPromedio} nula si ninguna Partida tiene Nota.
     * Asesinatos, muertes, asistencias y CS son promedios por Partida; {@code csPorMinuto} es nulo si la
     * duración suma 0 (KAN-57).
     */
    record ResumenCampeon(int campeonId, int partidas, int victorias, BigDecimal winrate, BigDecimal kda,
            BigDecimal notaPromedio, BigDecimal asesinatosPromedio, BigDecimal muertesPromedio,
            BigDecimal asistenciasPromedio, BigDecimal csPromedio, BigDecimal csPorMinuto) {
    }

    /** Alguien que jugó en el mismo equipo al menos 2 Partidas; solo su Riot ID. */
    record CompaneroFrecuente(String nombre, String etiqueta, int partidas, int victorias, BigDecimal winrate) {
    }

    record PuntoLp(Instant fecha, String tier, String division, int lp) {
    }

    /** Rango de una cola. {@code division} es nula de Maestro para arriba. */
    record Rango(Cola cola, String tier, String division, int lp, int victorias, int derrotas, Instant registradoEn) {
    }

    record RangoTemporada(String temporada, String nombre, Cola cola, String tier, String division, int lp) {
    }

    /**
     * Promedio de una Métrica del tier y Rol del Participante (KAN-87). {@code respaldo} es verdadero si es el
     * promedio global del Rol porque el tier tiene pocas muestras. Escala 4; sin cantidad de muestras.
     */
    record BenchmarkMetrica(String metrica, BigDecimal promedio, boolean respaldo) {
    }

    /**
     * Benchmarks del Participante: {@code tier} (código, p. ej. {@code GOLD}) es null si no se conoce. El campo
     * {@code benchmark} del Participante es null si no se pudo leer o no tiene Rol; {@code metricas} vacía si el
     * Rol no tiene datos.
     */
    record BenchmarkParticipante(String tier, List<BenchmarkMetrica> metricas) {
    }

    record MetricaDesglose(String metrica, BigDecimal valor, BigDecimal referencia) {
    }

    /**
     * Un Participante del detalle. Desde KAN-47 suma ítems (7 slots, null = vacío), hechizos, runa
     * principal, estilo secundario y nivel de campeón (nulos en Partidas anteriores a KAN-45) y su
     * duo probable (misma regla que el historial). Desde KAN-69 suma la build, nula si no hay datos. Desde
     * KAN-79 suma daño recibido, centinelas (colocadas, destruidas y de control) y nivel de invocador en
     * esa Partida, nulos en Partidas anteriores. {@code posicion} (0 a 9) es el orden del Participante en la
     * Partida (por id guardado): clave estable, no sensible y única que comparte con {@code /partidas/{id}/rangos}. Sin PUUID.
     */
    record Participante(String nombre, String etiqueta, int equipo, String rol, int campeonId, boolean gano,
            boolean abandono, int asesinatos, int muertes, int asistencias, int cs, int oro, int danoCampeones,
            int puntajeVision, int danoObjetivos, BigDecimal nota, Integer puesto, EstadoNota estado,
            List<MetricaDesglose> desglose, Rasgos rasgos, List<Integer> items, Integer hechizo1, Integer hechizo2,
            Integer runaPrincipal, Integer estiloSecundario, Integer nivelCampeon, boolean duo, Build build,
            Integer danoRecibido, Integer centinelasColocadas, Integer centinelasDestruidas,
            Integer centinelasControl, Integer nivelInvocador, int posicion, BenchmarkParticipante benchmark) {

        Participante conRasgos(Rasgos otros) {
            return new Participante(nombre, etiqueta, equipo, rol, campeonId, gano, abandono, asesinatos, muertes,
                    asistencias, cs, oro, danoCampeones, puntajeVision, danoObjetivos, nota, puesto, estado, desglose,
                    otros, items, hechizo1, hechizo2, runaPrincipal, estiloSecundario, nivelCampeon, duo, build,
                    danoRecibido, centinelasColocadas, centinelasDestruidas, centinelasControl, nivelInvocador, posicion, benchmark);
        }

        Participante conBenchmark(BenchmarkParticipante otro) {
            return new Participante(nombre, etiqueta, equipo, rol, campeonId, gano, abandono, asesinatos, muertes,
                    asistencias, cs, oro, danoCampeones, puntajeVision, danoObjetivos, nota, puesto, estado, desglose,
                    rasgos, items, hechizo1, hechizo2, runaPrincipal, estiloSecundario, nivelCampeon, duo, build,
                    danoRecibido, centinelasColocadas, centinelasDestruidas, centinelasControl, nivelInvocador, posicion,
                    otro);
        }

        Participante conDuo(boolean esDuo) {
            return new Participante(nombre, etiqueta, equipo, rol, campeonId, gano, abandono, asesinatos, muertes,
                    asistencias, cs, oro, danoCampeones, puntajeVision, danoObjetivos, nota, puesto, estado, desglose,
                    rasgos, items, hechizo1, hechizo2, runaPrincipal, estiloSecundario, nivelCampeon, esDuo, build,
                    danoRecibido, centinelasColocadas, centinelasDestruidas, centinelasControl, nivelInvocador, posicion, benchmark);
        }
    }

    /**
     * Runas completas, compras y habilidades de un Participante (KAN-69). Cada parte es nula si no hay
     * dato; una lista vacía es "no hubo".
     *
     * @param runasPrincipales del árbol principal; la primera es la runa clave
     * @param fragmentos       ofensivo, flexible y defensivo
     * @param compras          compras y ventas en orden, sin las deshechas
     * @param habilidades      una por nivel: 1 = Q, 2 = W, 3 = E, 4 = R
     */
    record Build(Integer estiloPrincipal, List<Integer> runasPrincipales, List<Integer> runasSecundarias,
            List<Integer> fragmentos, List<EventoItem> compras, List<Integer> habilidades) {
    }

    /** Un ítem comprado o vendido, con el segundo de la Partida. */
    record EventoItem(int segundo, int itemId, boolean venta) {
    }

    /**
     * Un rasgo de estilo frente a la media de su personaje y Rol (KAN-31).
     *
     * @param diferenciaPorcentual ya orientada: positiva = mejor que la media (en "muere poco", morir
     *                             menos da positivo)
     * @param muestra              Partidas con valor que forman la media
     */
    record Rasgo(String rasgo, BigDecimal valor, BigDecimal media, BigDecimal diferenciaPorcentual, long muestra) {
    }

    /**
     * Fortalezas y Puntos débiles de un Participante. {@code estado}: {@code CLASIFICADO} (las listas
     * pueden venir vacías: nada se aleja ±30 % de la media) o {@code SIN_DATOS} (no hay con qué comparar).
     */
    record Rasgos(String estado, List<Rasgo> fortalezas, List<Rasgo> puntosDebiles) {
    }

    /**
     * Rasgos de un jugador con un personaje (KAN-32, KAN-86). Misma forma siempre: con
     * {@code DATOS_INSUFICIENTES} las listas van vacías, {@code rol} null y {@code partidasUsadas} 0.
     * Con {@code OK}, {@code partidasUsadas} son las Partidas de Solo/Duo y Flex de la temporada
     * consideradas, y {@code rol} es el Rol si todas son del mismo y null si son de Roles distintos.
     */
    record RasgosPersonaje(String estado, int campeonId, String rol, int partidasUsadas, List<Rasgo> fortalezas,
            List<Rasgo> puntosDebiles) {
    }

    /** Detalle de una Partida: todos los Participantes, con Nota, Puesto y Desglose de la versión de lectura. */
    record Partida(String id, Cola cola, Instant inicio, int duracionSegundos, String versionJuego, boolean remake,
            boolean marcada, String versionFormula, List<Equipo> equipos, List<Participante> participantes) {

        Partida conParticipantes(List<Participante> otros) {
            return new Partida(id, cola, inicio, duracionSegundos, versionJuego, remake, marcada, versionFormula,
                    equipos, otros);
        }
    }

    /**
     * Un equipo del detalle (KAN-47). {@code gano} y {@code asesinatos} salen de sus Participantes;
     * {@code oro} es la suma del de sus Participantes (KAN-79); los objetivos, de KAN-45, son nulos en
     * Partidas anteriores o si Riot no los mandó.
     */
    record Equipo(int equipo, boolean gano, int asesinatos, int oro, Integer torres, Integer inhibidores, Integer dragones,
            Integer heraldos, Integer barones) {
    }
}
