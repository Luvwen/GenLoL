package com.genlol.api.ingesta;

/** Resultado no exitoso de una importación. Mensajes genéricos, sin datos de Riot. */
public sealed class IngestaException extends RuntimeException
        permits IngestaException.PerfilNoEncontrado, IngestaException.Reintentable, IngestaException.EnEspera {

    private IngestaException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }

    /** El Riot ID no existe en esa región. */
    public static final class PerfilNoEncontrado extends IngestaException {
        public PerfilNoEncontrado() {
            super("No existe un Perfil con ese Riot ID", null);
        }
    }

    /** No se pudo completar ahora. Lo ya guardado se conserva. */
    public static final class Reintentable extends IngestaException {

        /** Qué falló: define la respuesta HTTP (502 para Riot, 503 para lo propio). */
        public enum Motivo {
            RIOT, BASE, OCUPADO
        }

        private final Motivo motivo;

        public Reintentable(Motivo motivo, String mensaje, Throwable causa) {
            super(mensaje, causa);
            this.motivo = motivo;
        }

        public Motivo motivo() {
            return motivo;
        }
    }

    /** Todavía no se puede (cooldown del Perfil o tope global): reintentar en {@code segundos}. */
    public static final class EnEspera extends IngestaException {
        private final long segundos;

        public EnEspera(long segundos) {
            super("Todavía no se puede actualizar este Perfil", null);
            this.segundos = Math.max(segundos, 1);
        }

        public long segundos() {
            return segundos;
        }
    }
}
