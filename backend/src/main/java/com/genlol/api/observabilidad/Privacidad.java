package com.genlol.api.observabilidad;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Seudónimos para logs: un mismo valor da siempre el mismo código dentro de un proceso (sirve para
 * correlacionar), pero no se puede revertir ni comparar entre reinicios, porque la clave HMAC es
 * aleatoria y vive solo en memoria.
 */
public final class Privacidad {

    private static final Privacidad PROCESO = new Privacidad(claveAleatoria());

    private final byte[] clave;

    Privacidad(byte[] clave) {
        this.clave = clave.clone();
    }

    /** Seudónimo del proceso actual. */
    public static String seudonimo(String valor) {
        return PROCESO.codigo(valor);
    }

    String codigo(String valor) {
        if (valor == null || valor.isEmpty()) {
            return "-";
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clave, "HmacSHA256"));
            byte[] hash = mac.doFinal(valor.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 5);
        } catch (GeneralSecurityException e) {
            return "?";
        }
    }

    private static byte[] claveAleatoria() {
        byte[] clave = new byte[32];
        new SecureRandom().nextBytes(clave);
        return clave;
    }
}
