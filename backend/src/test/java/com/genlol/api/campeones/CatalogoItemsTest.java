package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** La clasificación de ítems completos (KAN-108) con un recorte del {@code item.json} de 16.24.1. */
class CatalogoItemsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    static CatalogoItems recorte() {
        try (InputStream datos = CatalogoItemsTest.class.getResourceAsStream("/ddragon/item-recorte.json")) {
            return CatalogoItems.desde(JSON.readTree(datos.readAllBytes()));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static CatalogoItems desde(String items) {
        return CatalogoItems.desde(JSON.readTree("{\"data\":{" + items + "}}"));
    }

    private static String item(int id, String resto) {
        return "\"" + id + "\":{\"maps\":{\"11\":true},\"gold\":{\"purchasable\":true}" + resto + "}";
    }

    @Test
    void conElRecorteRealSonCompletosLosLegendariosYLasBotasDeNivel2() {
        assertThat(recorte().completos()).containsExactlyInAnyOrder(
                2526,                       // solo se transforma en 2530, que no se compra
                3002,                       // hoy no se compra, pero hay Partidas viejas
                3003, 3004, 3031,
                3006, 3009, 3020, 3047,     // botas mejoradas, aunque tengan la de nivel 3
                3010,
                4646);                      // lleva GoldPer, como los de apoyo, pero no mejora a ninguno
    }

    @Test
    void noSonCompletosComponentesConsumiblesBaratijasApoyoNiBotasDeNivel3() {
        CatalogoItems catalogo = recorte();

        for (int id : new int[] {1001, 1036, 1055, 1101, 2003, 2530, 3040, 3070, 3113, 3133, 3145, 3340, 3364, 3865, 3867, 3869,
                3013, 3170, 3172, 3175, 3176}) {
            assertThat(catalogo.completo(id)).as("ítem %s", id).isFalse();
        }
    }

    @Test
    void conCamposFaltantesODeOtroTipoElItemNoEsCompletoYElRestoSigueIgual() {
        String bien = ",\"from\":[\"1\"],\"tags\":[]";
        CatalogoItems catalogo = desde(String.join(",",
                item(10, bien),
                "\"11\":{\"gold\":{},\"from\":[\"1\"],\"tags\":[]}",                       // sin mapas
                "\"12\":{\"maps\":{\"11\":\"true\"},\"from\":[\"1\"],\"tags\":[]}",        // mapa como texto
                "\"13\":{\"maps\":[true],\"from\":[\"1\"],\"tags\":[]}",
                item(14, ",\"tags\":[]"),                                                  // sin from
                item(15, ",\"from\":\"1\",\"tags\":[]"),
                item(16, ",\"from\":[1],\"tags\":[]"),
                item(17, ",\"from\":[\"1\"]"),                                             // sin tags
                item(18, ",\"from\":[\"1\"],\"tags\":\"Boots\""),
                item(19, ",\"from\":[\"1\"],\"tags\":[7]"),
                item(20, bien + ",\"into\":\"10\""),
                "\"21\":null", "\"22\":7",
                "\"abc\":{\"maps\":{\"11\":true},\"from\":[\"1\"],\"tags\":[]}",
                item(1234567, bien),                                                       // id demasiado largo
                // Sin "purchasable" legible, la mejora se toma como comprable.
                item(23, bien + ",\"into\":[\"24\"]"), "\"24\":{\"gold\":{\"purchasable\":\"no\"}}"));

        assertThat(catalogo.completos()).containsExactly(10);
    }

    @Test
    void losTopesDeItemsYDeComponentesSeRespetan() {
        String demasiados = IntStream.rangeClosed(1, CatalogoItems.MAXIMO_RELACIONADOS + 1)
                .mapToObj(i -> "\"" + i + "\"").collect(Collectors.joining(","));
        assertThat(desde(item(10, ",\"from\":[" + demasiados + "],\"tags\":[]")).completos()).isEmpty();

        String items = IntStream.rangeClosed(1, CatalogoItems.MAXIMO_ITEMS + 1).mapToObj(i -> item(i, ""))
                .collect(Collectors.joining(","));
        assertThatThrownBy(() -> desde(items)).isInstanceOf(IllegalArgumentException.class);
        for (String raro : new String[] {"[]", "{}", "{\"data\":[]}", "7"}) {
            assertThatThrownBy(() -> CatalogoItems.desde(JSON.readTree(raro)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    private static List<Integer> componentes(CatalogoItems catalogo, int item) {
        return catalogo.recetas().get(item).componentes().stream().map(Receta.Componente::id).toList();
    }

    @Test
    void conservaLaRecetaDeCadaCompletoYDescartaLasAnomalas() {
        CatalogoItems real = recorte();
        assertThat(real.recetas().keySet()).isEqualTo(real.completos());
        // Varios niveles, con repetidos; el 2022 no está en el recorte y queda sin componentes.
        assertThat(componentes(real, 3004)).containsExactly(3070, 3133, 1036, 2022, 1036, 1036);
        assertThat(componentes(real, 3006)).containsExactly(1001, 1042, 1042);
        assertThat(real.recetas().get(3004).componentes().get(1)).isEqualTo(new Receta.Componente(3133, 1, 5));

        String cadena = IntStream.rangeClosed(100, 108).mapToObj(i -> item(i, ",\"from\":[\"" + (i + 1) + "\"]"))
                .collect(Collectors.joining(","));
        String muchos = IntStream.rangeClosed(1, Receta.MAXIMO_COMPONENTES + 1).mapToObj(i -> "\"7\"")
                .collect(Collectors.joining(","));
        CatalogoItems raro = desde(String.join(",", cadena,
                item(10, ",\"from\":[\"20\"],\"tags\":[]"), item(20, ",\"from\":[\"21\"]"),
                item(21, ",\"from\":[\"20\"]"),                                             // ciclo
                item(11, ",\"from\":[\"11\"],\"tags\":[]"),
                item(12, ",\"from\":[\"22\"],\"tags\":[]"), item(22, ",\"from\":7"),        // from ilegible
                item(13, ",\"from\":[\"101\"],\"tags\":[]"),                                // demasiados niveles
                item(14, ",\"from\":[\"102\"],\"tags\":[]"),                                // justo en el tope
                item(15, ",\"from\":[" + muchos + "],\"tags\":[]")));
        assertThat(raro.completos()).contains(10, 12, 13, 14, 15);
        assertThat(raro.recetas()).containsOnlyKeys(14);
        assertThat(componentes(raro, 14)).hasSize(Receta.MAXIMA_PROFUNDIDAD);
    }
}
