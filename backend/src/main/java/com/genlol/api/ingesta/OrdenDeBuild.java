package com.genlol.api.ingesta;

import static com.genlol.api.ingesta.DatosRiot.entero;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import tools.jackson.databind.JsonNode;

import com.genlol.api.riot.CronologiaRiot;

/**
 * Orden de compra y de habilidades de un Participante (KAN-69), sacado de la cronología de Match-v5.
 * Una lista con un evento inválido o demasiado larga queda null entera: con un hueco, el orden sería
 * falso. Vacía = Riot mandó la cronología y no hubo eventos.
 *
 * @param compras     compras y ventas en orden, sin las que el jugador deshizo
 * @param habilidades una por nivel, en orden (1 = Q, 2 = W, 3 = E, 4 = R), sin evoluciones
 */
record OrdenDeBuild(List<EventoItem> compras, List<Integer> habilidades) {

    /** @param segundo desde el inicio de la Partida */
    record EventoItem(int segundo, int itemId, boolean venta) {
    }

    /** Topes: coinciden con los CHECK de participante_build. */
    static final int EVENTOS_MAXIMOS = 300;
    static final int HABILIDADES_MAXIMAS = 30;
    /** Más alto que en {@link Equipamiento}: los ítems de Arena tienen seis cifras. */
    static final int ITEM_MAXIMO = 999_999;
    /** Hasta 16 jugadores (Arena), con margen. */
    private static final int PARTICIPANTE_MAXIMO = 100;

    private static final Set<String> TIPOS = Set.of("ITEM_PURCHASED", "ITEM_SOLD", "ITEM_UNDO", "SKILL_LEVEL_UP");

    /**
     * Orden de cada Participante, por PUUID. Vacío si la cronología no sirve: falta, es de otra Partida
     * o no dice quién es cada jugador.
     */
    static Map<String, OrdenDeBuild> de(String idPedido, CronologiaRiot riot) {
        if (riot == null || riot.metadata() == null || !idPedido.equals(riot.metadata().matchId()) || riot.info() == null
                || riot.info().participants() == null || riot.info().frames() == null) {
            return Map.of();
        }
        Map<Integer, Armado> porNumero = new HashMap<>();
        Map<String, Armado> porPuuid = new HashMap<>();
        for (CronologiaRiot.Participante p : riot.info().participants()) {
            Integer numero = p == null ? null : entero(p.participantId(), 1, PARTICIPANTE_MAXIMO);
            if (numero == null || p.puuid() == null || "BOT".equals(p.puuid())) {
                continue;
            }
            Armado armado = new Armado();
            if (porNumero.putIfAbsent(numero, armado) != null || porPuuid.putIfAbsent(p.puuid(), armado) != null) {
                return Map.of();                // repetidos: no se sabe de quién es cada evento
            }
        }
        riot.info().frames().stream()
                .filter(c -> c != null && c.events() != null)
                .flatMap(c -> c.events().stream())
                .filter(Objects::nonNull)
                .forEach(e -> {
                    String tipo = texto(e.type());
                    Integer numero = entero(e.participantId(), 0, PARTICIPANTE_MAXIMO);
                    Armado armado = numero == null ? null : porNumero.get(numero);
                    if (armado != null && tipo != null && TIPOS.contains(tipo)) {
                        armado.sumar(tipo, e);
                    }
                });
        Map<String, OrdenDeBuild> ordenes = new HashMap<>();
        porPuuid.forEach((puuid, armado) -> ordenes.put(puuid, armado.orden()));
        return Map.copyOf(ordenes);
    }

    private static String texto(JsonNode valor) {
        return valor != null && valor.isString() ? valor.asString() : null;
    }

    /** Lo que se va juntando de un Participante; una lista pasa a null apenas aparece algo inválido. */
    private static final class Armado {
        private List<EventoItem> compras = new ArrayList<>();
        private List<Integer> habilidades = new ArrayList<>();

        void sumar(String tipo, CronologiaRiot.Evento e) {
            switch (tipo) {
                case "SKILL_LEVEL_UP" -> subir(e);
                case "ITEM_UNDO" -> deshacer(e);
                default -> anotar(e, "ITEM_SOLD".equals(tipo));
            }
        }

        private void subir(CronologiaRiot.Evento e) {
            // Las evoluciones (Kha'Zix, Kai'Sa, Viktor) no gastan un punto de nivel.
            if (habilidades == null || "EVOLVE".equals(texto(e.levelUpType()))) {
                return;
            }
            Integer habilidad = entero(e.skillSlot(), 1, 4);
            if (habilidad == null) {
                habilidades = null;
            } else {
                habilidades.add(habilidad);
            }
        }

        private void anotar(CronologiaRiot.Evento e, boolean venta) {
            if (compras == null) {
                return;
            }
            Integer milisegundos = entero(e.timestamp(), 0, Integer.MAX_VALUE);
            Integer item = entero(e.itemId(), 1, ITEM_MAXIMO);
            if (milisegundos == null || item == null) {
                compras = null;
            } else {
                compras.add(new EventoItem(milisegundos / 1000, item, venta));
            }
        }

        /**
         * Quita la última compra o venta de ese ítem: en la Partida no llegó a pasar. Riot a veces no
         * dice cuál fue (los dos ids en 0) o nombra uno que no está, como al cambiar de baratija. Ahí se
         * quita el último movimiento: el juego deshace siempre en ese orden.
         */
        private void deshacer(CronologiaRiot.Evento e) {
            if (compras == null) {
                return;
            }
            Integer comprado = entero(e.beforeId(), 0, ITEM_MAXIMO);
            Integer vendido = entero(e.afterId(), 0, ITEM_MAXIMO);
            if (comprado == null || vendido == null) {
                compras = null;                 // dato ilegible: el orden podría ser falso
                return;
            }
            boolean venta = comprado == 0;
            int item = venta ? vendido : comprado;
            for (int i = compras.size() - 1; i >= 0; i--) {
                if (compras.get(i).itemId() == item && compras.get(i).venta() == venta) {
                    compras.remove(i);
                    return;
                }
            }
            if (!compras.isEmpty()) {
                compras.removeLast();
            }
        }

        OrdenDeBuild orden() {
            return new OrdenDeBuild(
                    compras == null || compras.size() > EVENTOS_MAXIMOS ? null : List.copyOf(compras),
                    habilidades == null || habilidades.size() > HABILIDADES_MAXIMAS ? null : List.copyOf(habilidades));
        }
    }
}
