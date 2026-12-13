package com.genlol.api.riot;

/**
 * Error al consultar la Riot API. Los mensajes son genéricos: nunca incluyen la clave, la URL
 * completa ni el cuerpo de la respuesta de Riot.
 */
public sealed class RiotException extends RuntimeException
        permits RiotException.NoEncontrado, RiotException.ClaveInvalida, RiotException.NoDisponible,
        RiotException.SolicitudRechazada {

    private RiotException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }

    /** 404: el Riot ID, el PUUID o la Partida no existen. No se reintenta. */
    public static final class NoEncontrado extends RiotException {
        public NoEncontrado() {
            super("Riot no encontró el recurso", null);
        }
    }

    /** 401/403: la clave falta, venció o no tiene permiso. No se reintenta. */
    public static final class ClaveInvalida extends RiotException {
        public ClaveInvalida(int estado) {
            super("Riot rechazó la clave de API (HTTP " + estado + ")", null);
        }
    }

    /** 429/5xx/red tras agotar los reintentos, o circuito abierto. */
    public static sealed class NoDisponible extends RiotException {
        public NoDisponible(String detalle, Throwable causa) {
            super("Riot no está disponible: " + detalle, causa);
        }
    }

    /**
     * Riot respondió 200, pero el cuerpo no se entiende o pasa el tope de tamaño. Es un problema de ese
     * pedido: quien recorre varios puede seguir con el siguiente.
     */
    public static final class RespuestaInvalida extends NoDisponible {
        public RespuestaInvalida() {
            super("respuesta inválida de Riot", null);
        }
    }

    /** Otro 4xx: la petición no es válida para Riot. No se reintenta. */
    public static final class SolicitudRechazada extends RiotException {
        public SolicitudRechazada(int estado) {
            super("Riot rechazó la petición (HTTP " + estado + ")", null);
        }
    }
}
