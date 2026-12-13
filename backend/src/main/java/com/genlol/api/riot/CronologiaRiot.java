package com.genlol.api.riot;

import tools.jackson.databind.JsonNode;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Cronología (timeline) de Match-v5, solo con lo que usa la build (KAN-69). La respuesta es grande:
 * se lee en streaming y todo lo demás (posiciones, oro por minuto, daño) se descarta sin guardarlo en
 * memoria. Los valores van como JsonNode: uno malformado queda null sin romper el resto, y se validan
 * en {@code OrdenDeBuild}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CronologiaRiot(Metadata metadata, Info info) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Metadata(String matchId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Info(List<Participante> participants, List<Cuadro> frames) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Participante(JsonNode participantId, String puuid) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Cuadro(List<Evento> events) {
    }

    /**
     * @param timestamp   milisegundos desde el inicio de la Partida
     * @param beforeId    en ITEM_UNDO, el ítem cuya compra se deshace (0 si se deshace una venta)
     * @param afterId     en ITEM_UNDO, el ítem cuya venta se deshace (0 si se deshace una compra).
     *                    A veces los dos vienen en 0
     * @param levelUpType en SKILL_LEVEL_UP: NORMAL o EVOLVE
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Evento(JsonNode type, JsonNode timestamp, JsonNode participantId, JsonNode itemId, JsonNode beforeId,
            JsonNode afterId, JsonNode skillSlot, JsonNode levelUpType) {
    }
}
