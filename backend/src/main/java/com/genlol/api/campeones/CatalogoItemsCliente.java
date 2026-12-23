package com.genlol.api.campeones;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Descarga el catálogo de ítems de Data Dragon (KAN-108): la versión vigente y su {@code item.json}. Cliente propio,
 * sin la clave de Riot, sin seguir redirecciones, con un tope de bytes por respuesta y un plazo que cubre los dos
 * pedidos juntos, incluido un cuerpo que llega de a poco.
 */
class CatalogoItemsCliente implements Supplier<CatalogoItems>, AutoCloseable {

    /** Sin mensaje de la causa ni URL: solo lo que va al log. {@code estado} nulo = no hubo respuesta. */
    static final class Fallo extends RuntimeException {
        private final Integer estado;
        private final String tipo;

        Fallo(Integer estado, String tipo) {
            super(tipo);
            this.estado = estado;
            this.tipo = tipo;
        }

        Integer estado() {
            return estado;
        }

        String tipo() {
            return tipo;
        }
    }

    private static final Pattern VERSION = Pattern.compile("\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}");

    private final String urlBase;
    private final Duration plazo;
    private final long tope;
    private final HttpClient http;
    private final JsonMapper json = JsonMapper.builder().build();

    CatalogoItemsCliente(String urlBase, Duration plazo, long tope) {
        this.urlBase = urlBase;
        this.plazo = plazo;
        this.tope = tope;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(plazo)
                .build();
    }

    /** @throws Fallo si no se puede obtener un catálogo con al menos un ítem completo */
    @Override
    public CatalogoItems get() {
        long limite = System.nanoTime() + plazo.toNanos();
        JsonNode versiones = pedir("/api/versions.json", limite);
        JsonNode version = versiones.isArray() ? versiones.get(0) : null;
        if (version == null || !version.isString() || !VERSION.matcher(version.asString()).matches()) {
            throw new Fallo(200, "VersionInvalida");
        }
        JsonNode items = pedir("/cdn/" + version.asString() + "/data/es_MX/item.json", limite);
        CatalogoItems catalogo;
        try {
            catalogo = CatalogoItems.desde(items);
        } catch (IllegalArgumentException e) {
            throw new Fallo(200, "CatalogoInvalido");
        }
        if (catalogo.completos().isEmpty()) {
            throw new Fallo(200, "CatalogoSinCompletos");
        }
        return catalogo;
    }

    private JsonNode pedir(String ruta, long limite) {
        long resta = limite - System.nanoTime();
        if (resta <= 0) {
            throw new Fallo(null, "PlazoAgotado");
        }
        var pedido = HttpRequest.newBuilder(URI.create(urlBase + ruta)).header("Accept", "application/json").build();
        var estado = new AtomicReference<Integer>();
        HttpResponse.BodyHandler<byte[]> acotado = HttpResponse.BodyHandlers
                .limiting(HttpResponse.BodyHandlers.ofByteArray(), tope);
        // El futuro se completa con el cuerpo entero: el plazo también cubre un cuerpo a goteo.
        var futuro = http.sendAsync(pedido, info -> {
            estado.set(info.statusCode());
            return acotado.apply(info);
        });
        HttpResponse<byte[]> respuesta;
        try {
            respuesta = futuro.get(resta, TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            futuro.cancel(true);
            throw new Fallo(estado.get(), "PlazoAgotado");
        } catch (ExecutionException e) {
            throw new Fallo(estado.get(), e.getCause().getClass().getSimpleName());
        } catch (InterruptedException e) {
            futuro.cancel(true);
            Thread.currentThread().interrupt();
            throw new Fallo(estado.get(), "Interrumpido");
        }
        if (respuesta.statusCode() != 200) {
            throw new Fallo(respuesta.statusCode(), "EstadoHttp");
        }
        try {
            return json.readTree(respuesta.body());
        } catch (JacksonException e) {
            throw new Fallo(200, e.getClass().getSimpleName());
        }
    }

    @Override
    public void close() {
        http.shutdownNow();
    }
}
