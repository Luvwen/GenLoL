package com.genlol.api.ingesta;

/** Resultado no exitoso de una importación. Mensajes genéricos, sin datos de Riot. */
public sealed class IngestaException extends RuntimeException
        permits IngestaException.PerfilNoEncontrado, IngestaException.Reintentable {

    private IngestaException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }

    /** El Riot ID no existe en esa región. */
    public static final class PerfilNoEncontrado extends IngestaException {
        public PerfilNoEncontrado() {
            super("No existe un Perfil con ese Riot ID", null);
        }
    }

    /** No se pudo completar ahora (Riot no disponible, cupo lleno). Lo ya guardado se conserva. */
    public static final class Reintentable extends IngestaException {
        public Reintentable(String mensaje, Throwable causa) {
            super(mensaje, causa);
        }
    }
}
