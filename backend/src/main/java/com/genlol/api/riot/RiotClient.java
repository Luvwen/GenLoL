package com.genlol.api.riot;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.DefaultUriBuilderFactory;

/**
 * Cliente de la Riot API. Cada llamada pasa por el límite de tasa del cluster, reintenta 429
 * (respetando Retry-After) y 5xx/errores de red con backoff, y traduce el resto a
 * {@link RiotException}. La clave va solo en la cabecera y nunca se loguea.
 */
public class RiotClient {

    private static final Logger log = LoggerFactory.getLogger(RiotClient.class);

    static final String CUENTA_POR_RIOT_ID = "/riot/account/v1/accounts/by-riot-id/{nombre}/{etiqueta}";
    static final String CUENTA_POR_PUUID = "/riot/account/v1/accounts/by-puuid/{puuid}";
    static final String IDS_DE_PARTIDAS = "/lol/match/v5/matches/by-puuid/{puuid}/ids?start={inicio}&count={cantidad}";
    /** Solo ranked (KAN-101); el {@code type} es fijo, nunca viene de afuera. */
    static final String IDS_DE_PARTIDAS_RANKED = "/lol/match/v5/matches/by-puuid/{puuid}/ids?type=ranked&count={cantidad}";
    static final String PARTIDA = "/lol/match/v5/matches/{id}";
    static final String CRONOLOGIA = "/lol/match/v5/matches/{id}/timeline";
    static final String RANGOS = "/lol/league/v4/entries/by-puuid/{puuid}";
    static final String INVOCADOR = "/lol/summoner/v4/summoners/by-puuid/{puuid}";
    /** {liga} y {cola} salen siempre de {@link TierApex#segmento()} y {@link ColaApex#codigoRiot()}, nunca de un texto externo. */
    static final String LIGA_APEX = "/lol/league/v4/{liga}/by-queue/{cola}";

    /** Tope de cada respuesta. La más grande es la cronología, de un par de MB. */
    static final long MAXIMO_BYTES = 8L * 1024 * 1024;

    /** Tope del bloqueo por un Retry-After muy largo. */
    private static final Duration BLOQUEO_MAXIMO = Duration.ofHours(1);

    private static final Pattern PUUID = Pattern.compile("^[A-Za-z0-9_-]{1,78}$");
    private static final Pattern ID_PARTIDA = Pattern.compile("^[A-Z0-9]{2,5}_[0-9]{1,20}$");
    private static final ParameterizedTypeReference<List<String>> LISTA_DE_IDS = new ParameterizedTypeReference<>() {
    };
    private static final ParameterizedTypeReference<List<RangoRiot>> LISTA_DE_RANGOS = new ParameterizedTypeReference<>() {
    };

    private final RiotClienteProperties props;
    private final RestClient http;
    private final LimitadorDeTasa limitador;
    private final PoliticaDeReintentos reintentos;
    private final Circuito circuito;
    private final Dormidor dormidor;
    private final Clock reloj;
    private final MeterRegistry metricas;

    public RiotClient(String apiKey, RiotClienteProperties props, Clock reloj, Dormidor dormidor) {
        this(apiKey, props, reloj, dormidor, new SimpleMeterRegistry());
    }

    /** Con el registro de métricas de la app (uso de la cuota de Riot). */
    public RiotClient(String apiKey, RiotClienteProperties props, Clock reloj, Dormidor dormidor, MeterRegistry metricas) {
        this(apiKey, props, reloj, dormidor, () -> ThreadLocalRandom.current().nextDouble(), metricas);
    }

    /** Con el azar del jitter inyectable (tests). */
    RiotClient(String apiKey, RiotClienteProperties props, Clock reloj, Dormidor dormidor, DoubleSupplier azar) {
        this(apiKey, props, reloj, dormidor, azar, new SimpleMeterRegistry());
    }

    private RiotClient(String apiKey, RiotClienteProperties props, Clock reloj, Dormidor dormidor, DoubleSupplier azar,
            MeterRegistry metricas) {
        this.metricas = metricas;
        this.props = props;
        this.reloj = reloj;
        this.dormidor = dormidor;
        this.limitador = new LimitadorDeTasa(props.limites(), props.esperaMaxima(), reloj, dormidor);
        this.reintentos = new PoliticaDeReintentos(props.backoffInicial(), props.backoffMaximo(),
                props.esperaMaxima(), azar);
        this.circuito = new Circuito(props.fallasParaAbrirCircuito(), props.circuitoAbierto(), reloj);

        var fabrica = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(props.timeoutConexion()).build());
        fabrica.setReadTimeout(props.timeoutLectura());
        // Codifica también los caracteres reservados de las variables ('/', '?', '#'...).
        var uris = new DefaultUriBuilderFactory();
        uris.setEncodingMode(DefaultUriBuilderFactory.EncodingMode.VALUES_ONLY);
        this.http = RestClient.builder()
                .requestFactory(fabrica)
                .uriBuilderFactory(uris)
                .requestInterceptor((pedido, cuerpo, red) -> new CuerpoAcotado(red.execute(pedido, cuerpo), MAXIMO_BYTES))
                .defaultHeader("X-Riot-Token", apiKey)
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /** Account-v1: Riot ID → cuenta (con PUUID). */
    public CuentaRiot cuentaPorRiotId(RiotId riotId, Plataforma plataforma) {
        return ejecutar(plataforma.clusterCuentas().host(), "cuenta", CUENTA_POR_RIOT_ID,
                Map.of("nombre", riotId.nombre(), "etiqueta", riotId.etiqueta()),
                ParameterizedTypeReference.forType(CuentaRiot.class));
    }

    /**
     * Account-v1 por PUUID con baja prioridad (KAN-90): para completar el Riot ID de los jugadores Apex.
     * No espera ni reintenta: sin cupo inmediato devuelve vacío sin llamar a Riot. Un 404 lanza
     * {@link RiotException.NoEncontrado}; un 429, un error de Riot o el circuito abierto lanzan
     * {@link RiotException.NoDisponible} (el 429 además frena al host); 401/403, {@link RiotException.ClaveInvalida}.
     * Un 2xx sin cuerpo lanza {@link RiotException.RespuestaInvalida}.
     *
     * @return la cuenta, o vacío si no hubo cupo
     */
    public Optional<CuentaRiot> cuentaPorPuuidSiHayCupo(String puuid, Plataforma plataforma) {
        validar(PUUID, puuid, "PUUID");
        try {
            CuentaRiot cuenta = ejecutar(plataforma.clusterCuentas().host(), "cuenta_por_puuid_terceros",
                    CUENTA_POR_PUUID, Map.of("puuid", puuid), ParameterizedTypeReference.forType(CuentaRiot.class), true);
            return Optional.of(sinCuerpoInvalido(cuenta));
        } catch (SinCupo e) {
            return Optional.empty();
        }
    }

    /** Match-v5: ids de las Partidas de un PUUID, de la más nueva a la más vieja. */
    public List<String> idsDePartidas(String puuid, Plataforma plataforma, int inicio, int cantidad) {
        validar(PUUID, puuid, "PUUID");
        if (inicio < 0 || cantidad < 1 || cantidad > 100) {
            throw new IllegalArgumentException("inicio >= 0 y cantidad entre 1 y 100");
        }
        return ejecutar(plataforma.clusterPartidas().host(), "ids_partidas", IDS_DE_PARTIDAS,
                Map.of("puuid", puuid, "inicio", inicio, "cantidad", cantidad), LISTA_DE_IDS);
    }

    /**
     * Match-v5 con baja prioridad (KAN-101): ids de las últimas Partidas ranked de un PUUID que no es el del
     * usuario que busca, de la más nueva a la más vieja. Mismas reglas que {@link #cuentaPorPuuidSiHayCupo}:
     * sin cupo inmediato devuelve vacío sin llamar a Riot; 404, 429/5xx/circuito abierto y clave inválida
     * lanzan {@link RiotException}; un 2xx sin cuerpo, {@link RiotException.RespuestaInvalida}.
     *
     * @return los ids (posiblemente ninguno), o vacío si no hubo cupo
     */
    public Optional<List<String>> idsDePartidasRankedSiHayCupo(String puuid, Plataforma plataforma, int cantidad) {
        validar(PUUID, puuid, "PUUID");
        if (cantidad < 1 || cantidad > 100) {
            throw new IllegalArgumentException("cantidad entre 1 y 100");
        }
        try {
            List<String> ids = ejecutar(plataforma.clusterPartidas().host(), "ids_partidas_ranked_terceros",
                    IDS_DE_PARTIDAS_RANKED, Map.of("puuid", puuid, "cantidad", cantidad), LISTA_DE_IDS, true);
            return Optional.of(sinCuerpoInvalido(ids));
        } catch (SinCupo e) {
            return Optional.empty();
        }
    }

    /**
     * Match-v5 con baja prioridad (KAN-101): detalle de una Partida de un tercero. Mismas reglas que
     * {@link #idsDePartidasRankedSiHayCupo}.
     *
     * @return la Partida, o vacío si no hubo cupo
     */
    public Optional<PartidaRiot> partidaSiHayCupo(String idPartida, Plataforma plataforma) {
        validar(ID_PARTIDA, idPartida, "id de Partida");
        try {
            PartidaRiot partida = ejecutar(plataforma.clusterPartidas().host(), "partida_terceros", PARTIDA,
                    Map.of("id", idPartida), ParameterizedTypeReference.forType(PartidaRiot.class), true);
            return Optional.of(sinCuerpoInvalido(partida));
        } catch (SinCupo e) {
            return Optional.empty();
        }
    }

    /** Match-v5: detalle de una Partida. */
    public PartidaRiot partida(String idPartida, Plataforma plataforma) {
        validar(ID_PARTIDA, idPartida, "id de Partida");
        return ejecutar(plataforma.clusterPartidas().host(), "partida", PARTIDA, Map.of("id", idPartida),
                ParameterizedTypeReference.forType(PartidaRiot.class));
    }

    /**
     * Match-v5: cronología de una Partida (KAN-69), para el orden de compra y de habilidades. No todas
     * las Partidas la tienen: un 404 acá no significa que la Partida no exista.
     */
    public CronologiaRiot cronologia(String idPartida, Plataforma plataforma) {
        validar(ID_PARTIDA, idPartida, "id de Partida");
        return ejecutar(plataforma.clusterPartidas().host(), "cronologia", CRONOLOGIA, Map.of("id", idPartida),
                ParameterizedTypeReference.forType(CronologiaRiot.class));
    }

    /**
     * Match-v5 con baja prioridad (KAN-111): cronología de una Partida de terceros, para la Muestra Apex.
     * Mismas reglas que {@link #partidaSiHayCupo}.
     *
     * @return la cronología, o vacío si no hubo cupo
     */
    public Optional<CronologiaRiot> cronologiaSiHayCupo(String idPartida, Plataforma plataforma) {
        validar(ID_PARTIDA, idPartida, "id de Partida");
        try {
            CronologiaRiot cronologia = ejecutar(plataforma.clusterPartidas().host(), "cronologia_terceros",
                    CRONOLOGIA, Map.of("id", idPartida), ParameterizedTypeReference.forType(CronologiaRiot.class),
                    true);
            return Optional.of(sinCuerpoInvalido(cronologia));
        } catch (SinCupo e) {
            return Optional.empty();
        }
    }

    /**
     * League-v4: rango actual del PUUID en cada cola clasificatoria. Va al host de la plataforma
     * (la2, euw1...), no al del cluster, con su propio límite de tasa. Sin colas: lista vacía.
     */
    public List<RangoRiot> rangos(String puuid, Plataforma plataforma) {
        validar(PUUID, puuid, "PUUID");
        List<RangoRiot> rangos = ejecutar(plataforma.codigo(), "rangos", RANGOS, Map.of("puuid", puuid), LISTA_DE_RANGOS);
        return rangos == null ? List.of() : rangos;
    }

    /**
     * League-v4 con baja prioridad (KAN-79): rango de un PUUID que no es el del usuario que busca. No
     * espera ni reintenta: si no hay cupo inmediato en el límite de tasa devuelve vacío sin llamar a
     * Riot; si el circuito está abierto o Riot falla lanza {@link RiotException}. Así nunca le quita
     * turno a las búsquedas.
     *
     * @return las entradas de League-v4, o vacío si no hubo cupo
     */
    public Optional<List<RangoRiot>> rangosSiHayCupo(String puuid, Plataforma plataforma) {
        validar(PUUID, puuid, "PUUID");
        List<RangoRiot> rangos;
        try {
            rangos = ejecutar(plataforma.codigo(), "rangos_terceros", RANGOS, Map.of("puuid", puuid), LISTA_DE_RANGOS,
                    true);
        } catch (SinCupo e) {
            return Optional.empty();
        }
        return Optional.of(rangos == null ? List.of() : rangos);
    }

    /**
     * League-v4 Apex con baja prioridad (KAN-89): la liga completa de un tier Apex en una cola, para el
     * snapshot. Igual que {@link #rangosSiHayCupo}: no espera ni reintenta; sin cupo inmediato devuelve
     * vacío sin llamar a Riot, y con el circuito abierto o si Riot falla lanza {@link RiotException}.
     * Usa el host de la plataforma; la cola y el tier son enums, así que nada externo llega a la URL.
     *
     * @return la liga, o vacío si no hubo cupo
     */
    public Optional<LigaApexRiot> ligaApexSiHayCupo(Plataforma plataforma, ColaApex cola, TierApex tier) {
        LigaApexRiot liga;
        try {
            liga = ejecutar(plataforma.codigo(), "liga_apex", LIGA_APEX,
                    Map.of("liga", tier.segmento(), "cola", cola.codigoRiot()),
                    ParameterizedTypeReference.forType(LigaApexRiot.class), true);
        } catch (SinCupo e) {
            return Optional.empty();
        }
        return Optional.of(liga == null ? new LigaApexRiot(tier.name(), cola.codigoRiot(), List.of()) : liga);
    }

    /**
     * Summoner-v4: ícono y nivel actuales del PUUID (KAN-56). Como League-v4, va al host de la
     * plataforma con su propio límite de tasa.
     */
    public InvocadorRiot invocador(String puuid, Plataforma plataforma) {
        validar(PUUID, puuid, "PUUID");
        return ejecutar(plataforma.codigo(), "invocador", INVOCADOR, Map.of("puuid", puuid),
                ParameterizedTypeReference.forType(InvocadorRiot.class));
    }

    /**
     * Summoner-v4 con baja prioridad (KAN-90): ícono y nivel de un PUUID que no es el del usuario que
     * busca. Mismas reglas que {@link #cuentaPorPuuidSiHayCupo}, en el host de la plataforma.
     *
     * @return el invocador, o vacío si no hubo cupo
     */
    public Optional<InvocadorRiot> invocadorSiHayCupo(String puuid, Plataforma plataforma) {
        validar(PUUID, puuid, "PUUID");
        try {
            InvocadorRiot invocador = ejecutar(plataforma.codigo(), "invocador_terceros", INVOCADOR,
                    Map.of("puuid", puuid), ParameterizedTypeReference.forType(InvocadorRiot.class), true);
            return Optional.of(sinCuerpoInvalido(invocador));
        } catch (SinCupo e) {
            return Optional.empty();
        }
    }

    /**
     * @param host     host de Riot (cluster o plataforma): también es la clave del límite de tasa
     * @param endpoint nombre fijo del endpoint para la métrica de cuota
     */
    private <T> T ejecutar(String host, String endpoint, String plantilla, Map<String, ?> variables,
            ParameterizedTypeReference<T> tipo) {
        return ejecutar(host, endpoint, plantilla, variables, tipo, false);
    }

    /** Señal interna: la petición de baja prioridad no encontró cupo inmediato. */
    private static final class SinCupo extends RuntimeException {
        SinCupo() {
            super(null, null, false, false);
        }
    }

    /**
     * @param bajaPrioridad sin espera ni reintentos: sin cupo inmediato lanza {@link SinCupo} y ante un
     *                      error de Riot falla al primer intento (el 429 igual frena al host)
     */
    private <T> T ejecutar(String host, String endpoint, String plantilla, Map<String, ?> variables,
            ParameterizedTypeReference<T> tipo, boolean bajaPrioridad) {
        if (bajaPrioridad) {
            if (!circuito.cerrado()) {
                throw new RiotException.NoDisponible("demasiadas fallas seguidas, reintentar más tarde", null, true);
            }
        } else {
            circuito.verificar();
        }
        String url = props.urlBase().replace("{host}", host) + plantilla;

        for (int intento = 0; ; intento++) {
            if (bajaPrioridad) {
                if (!limitador.intentarAhora(host)) {
                    throw new SinCupo();
                }
            } else {
                limitador.adquirir(host);
            }
            Respuesta<T> respuesta;
            try {
                // exchange(fn) cierra la respuesta al terminar, también en los errores.
                respuesta = http.get().uri(url, variables).exchange((pedido, r) -> {
                    HttpStatusCode estado = r.getStatusCode();
                    T cuerpo = estado.is2xxSuccessful() ? r.bodyTo(tipo) : null;
                    return new Respuesta<>(estado.value(), r.getHeaders().getFirst("Retry-After"), cuerpo);
                });
            } catch (ResourceAccessException e) {
                // Timeout o conexión fallida: se trata como 5xx (reintentable).
                respuesta = new Respuesta<>(-1, null, null);
            } catch (RestClientException e) {
                if (!esCorteDeRed(e)) {
                    // JSON ilegible o fuera del tope: error genérico, sin reflejar lo que mandó Riot.
                    if (!bajaPrioridad) {
                        circuito.falla();
                    }
                    throw new RiotException.RespuestaInvalida();
                }
                // Se cortó mientras llegaba el cuerpo: reintentable, como una conexión fallida.
                respuesta = new Respuesta<>(-1, null, null);
            }

            int estado = respuesta.estado();
            // Uso de la cuota de Riot: cada intento cuenta, con su resultado (sin URL ni parámetros).
            metricas.counter("genlol.riot.solicitudes", "host", host, "endpoint", endpoint,
                    "resultado", resultadoMetrica(estado)).increment();
            // Las de baja prioridad no informan al circuito: ni lo abren ni lo cierran (es de las búsquedas).
            if (estado >= 200 && estado < 300) {
                if (!bajaPrioridad) {
                    circuito.exito();
                }
                return respuesta.cuerpo();
            }
            if (estado == 404) {
                if (!bajaPrioridad) {
                    circuito.exito();
                }
                throw new RiotException.NoEncontrado();
            }
            if (estado == 401 || estado == 403) {
                circuito.abrir();
                throw new RiotException.ClaveInvalida(estado);
            }
            boolean reintentable = estado == 429 || estado >= 500 || estado == -1;
            if (!reintentable) {
                if (!bajaPrioridad) {
                    circuito.exito();      // Riot respondió: no es una caída
                }
                throw new RiotException.SolicitudRechazada(estado);
            }
            if (intento >= props.maxReintentos() || bajaPrioridad) {
                if (bajaPrioridad) {
                    // Solo degrada a null: un 429 frena el host por su Retry-After; ningún error toca el circuito.
                    if (estado == 429) {
                        Duration pausa = reintentos.espera429(respuesta.retryAfter(), intento);
                        limitador.bloquear(host, reloj.instant().plus(pausa.compareTo(BLOQUEO_MAXIMO) > 0 ? BLOQUEO_MAXIMO : pausa));
                    }
                } else {
                    circuito.falla();
                }
                throw new RiotException.NoDisponible(estado == -1 ? "error de red" : "HTTP " + estado, null,
                        bajaPrioridad && estado == 429);
            }
            Duration espera;
            if (estado == 429) {
                // El 429 frena a todo el cluster, no solo a este hilo.
                espera = reintentos.espera429(respuesta.retryAfter(), intento);
                if (espera.compareTo(props.esperaMaxima()) > 0) {
                    circuito.falla();
                    // Los pedidos siguientes fallan sin salir a la red hasta que pase el plazo.
                    limitador.bloquear(host, reloj.instant().plus(espera.compareTo(BLOQUEO_MAXIMO) > 0 ? BLOQUEO_MAXIMO : espera));
                    throw new RiotException.NoDisponible("Riot pidió esperar más de lo permitido", null);
                }
                limitador.bloquear(host, reloj.instant().plus(espera));
            } else {
                espera = reintentos.backoff(intento);
                dormidor.dormir(espera);
            }
            log.warn("Riot respondió {} en {} {}; reintento {} de {} en {} ms", estado == -1 ? "error de red" : estado,
                    host, plantilla, intento + 1, props.maxReintentos(), espera.toMillis());
        }
    }

    private static boolean esCorteDeRed(Throwable e) {
        for (Throwable causa = e.getCause(); causa != null; causa = causa.getCause()) {
            if (causa instanceof IOException) {
                return !(causa instanceof CuerpoAcotado.DemasiadoGrande);
            }
        }
        return false;
    }

    /** Un 2xx sin cuerpo no es "sin cupo": es una respuesta inservible de ese pedido. */
    private static <T> T sinCuerpoInvalido(T cuerpo) {
        if (cuerpo == null) {
            throw new RiotException.RespuestaInvalida();
        }
        return cuerpo;
    }

    private static void validar(Pattern patron, String valor, String nombre) {
        if (valor == null || !patron.matcher(valor).matches()) {
            throw new IllegalArgumentException(nombre + " inválido");
        }
    }

    private record Respuesta<T>(int estado, String retryAfter, T cuerpo) {
    }

    /** Estado agrupado para la métrica: cardinalidad fija y lo que importa para la cuota. */
    static String resultadoMetrica(int estado) {
        if (estado == -1) {
            return "red";
        }
        if (estado == 404 || estado == 429) {
            return Integer.toString(estado);
        }
        if (estado >= 200 && estado < 300) {
            return "2xx";
        }
        return estado >= 500 && estado < 600 ? "5xx" : "otro";
    }
}
