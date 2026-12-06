package com.genlol.api.riot;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Riot ID ({@code Nombre#TAG}) validado. Nombre: 3 a 16 letras, números, espacios, punto o guion
 * bajo. TAG: 3 a 5 letras o números. Se normaliza (NFC, sin espacios en los extremos ni dobles).
 */
public record RiotId(String nombre, String etiqueta) {

    private static final Pattern NOMBRE = Pattern.compile("^[\\p{L}\\p{M}\\p{N} ._]{3,16}$");
    private static final Pattern ETIQUETA = Pattern.compile("^[\\p{L}\\p{N}]{3,5}$");

    public RiotId {
        nombre = normalizar(nombre);
        etiqueta = normalizar(etiqueta);
        if (!NOMBRE.matcher(nombre).matches()) {
            throw new RiotIdInvalidoException("El nombre del Riot ID no es válido");
        }
        if (!ETIQUETA.matcher(etiqueta).matches()) {
            throw new RiotIdInvalidoException("El TAG del Riot ID no es válido");
        }
    }

    /** Parsea {@code Nombre#TAG}. */
    public static RiotId parsear(String texto) {
        if (texto == null) {
            throw new RiotIdInvalidoException("Falta el Riot ID");
        }
        int separador = texto.lastIndexOf('#');
        if (separador < 0 || texto.indexOf('#') != separador) {
            throw new RiotIdInvalidoException("El Riot ID debe tener la forma Nombre#TAG");
        }
        return new RiotId(texto.substring(0, separador), texto.substring(separador + 1));
    }

    /**
     * Parsea el Riot ID de una URL, con la forma {@code Nombre-TAG} ({@code #} no puede ir en una
     * ruta). El nombre no admite guiones, así que el último separa nombre y TAG.
     */
    public static RiotId parsearRuta(String texto) {
        if (texto == null) {
            throw new RiotIdInvalidoException("Falta el Riot ID");
        }
        int separador = texto.lastIndexOf('-');
        if (separador < 0) {
            throw new RiotIdInvalidoException("El Riot ID debe tener la forma Nombre-TAG");
        }
        return new RiotId(texto.substring(0, separador), texto.substring(separador + 1));
    }

    private static String normalizar(String valor) {
        if (valor == null) {
            return "";
        }
        return Normalizer.normalize(valor, Normalizer.Form.NFC).strip().replaceAll("\\s+", " ");
    }

    /** {@code Nombre#TAG}, para mostrar. */
    public String texto() {
        return nombre + "#" + etiqueta;
    }

    /** Enmascarado: el Riot ID es dato personal y no debe terminar en logs por accidente. */
    @Override
    public String toString() {
        return "RiotId[***]";
    }
}
