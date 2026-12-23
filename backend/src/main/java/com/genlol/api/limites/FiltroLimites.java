package com.genlol.api.limites;

import com.genlol.api.config.GenlolProperties;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Límites por IP (KAN-25) sobre toda la API pública, con bloqueo temporal ante enumeración y topes más
 * estrictos en:
 * <ul>
 *   <li>la búsqueda (puede importar desde Riot),</li>
 *   <li>los rangos de una Partida (KAN-79, llama a Riot),</li>
 *   <li>la Actualización,</li>
 *   <li>el leaderboard Apex (KAN-91, contra el scraping),</li>
 *   <li>las estadísticas de campeón (KAN-106; cuenta GET y HEAD).</li>
 * </ul>
 * Al pasarse responde 429 {@code LIMITE_EXCEDIDO} con Retry-After, sin llegar a los controladores.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
class FiltroLimites extends OncePerRequestFilter {

    private static final Pattern PERFIL = Pattern.compile("^/perfiles/([^/]+)/([^/]+)$");
    /** Rasgos por personaje (KAN-32), resumen y serie de LP (KAN-40) e historial (KAN-46): no consultan a Riot, pero sirven para enumerar Perfiles. */
    private static final Pattern LECTURA_SIN_RIOT = Pattern.compile("^/perfiles/([^/]+)/([^/]+)/(?:personajes/[^/]+/rasgos|resumen|lp|partidas)$");
    /** Rangos de los Participantes de una Partida (KAN-79): puede llamar a Riot hasta 10 veces por pedido. */
    private static final Pattern RANGOS_DE_PARTIDA = Pattern.compile("^/partidas/[^/]+/rangos$");
    /** Leaderboard Apex (KAN-91): no llama a Riot en la lectura, pero un tope propio frena el scraping de listas. */
    private static final Pattern LEADERBOARD = Pattern.compile("^/leaderboard$");
    /**
     * Estadísticas de campeón (KAN-106): cada combinación nueva de filtros agrega en la base, y desde KAN-111
     * un pedido puede disparar el ciclo que consulta a Riot (con su propio lease).
     */
    private static final Pattern ESTADISTICAS_DE_CAMPEON = Pattern.compile("^/campeones/[^/]+/estadisticas$");
    private static final Pattern ACTUALIZAR = Pattern.compile("^/perfiles/[^/]+/[^/]+/actualizar$");
    private static final String CUERPO = """
            {"type":"about:blank","title":"Too Many Requests","status":429,\
            "detail":"Demasiadas peticiones: probá de nuevo en unos segundos.","codigo":"LIMITE_EXCEDIDO"}""";

    private final LimitesProperties props;
    private final LimitadorPorIp limitador;
    private final Set<String> origenes;
    private final MeterRegistry metricas;
    private final ClienteIp clienteIp;

    @Autowired
    FiltroLimites(LimitesProperties props, GenlolProperties genlol, MeterRegistry metricas, ClienteIp clienteIp) {
        this(props, genlol, metricas, clienteIp, Clock.systemUTC());
    }

    FiltroLimites(LimitesProperties props, GenlolProperties genlol, MeterRegistry metricas, ClienteIp clienteIp,
            Clock reloj) {
        this.metricas = metricas;
        this.clienteIp = clienteIp;
        this.props = props;
        this.limitador = new LimitadorPorIp(props, reloj);
        this.origenes = Set.copyOf(genlol.cors().allowedOrigins());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest pedido) {
        String ruta = RutaPedido.de(pedido);
        return !props.habilitado() || "OPTIONS".equals(pedido.getMethod())
                || !(ruta.startsWith("/perfiles/") || ruta.startsWith("/partidas/") || ruta.startsWith("/leaderboard")
                        || ruta.startsWith("/campeones/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest pedido, HttpServletResponse respuesta, FilterChain cadena)
            throws ServletException, IOException {
        String ip = clienteIp.clave(pedido);
        String ruta = RutaPedido.de(pedido);
        long espera = limitador.bloqueada(ip);
        String nivel = "enumeracion";
        if (espera == 0) {
            nivel = "general";
            espera = limitador.intentar("g|" + ip, props.general());
        }
        if (espera == 0 && "POST".equals(pedido.getMethod()) && ACTUALIZAR.matcher(ruta).matches()) {
            nivel = "actualizar";
            espera = limitador.intentar("a|" + ip, props.actualizar());
        }
        Matcher perfil = PERFIL.matcher(ruta);
        if (espera == 0 && "GET".equals(pedido.getMethod()) && perfil.matches()) {
            nivel = "busqueda";
            espera = limitador.intentar("b|" + ip, props.busqueda());
            if (espera == 0) {
                nivel = "enumeracion";
                // Región + Riot ID normalizados de la URL, solo en memoria y por poco tiempo.
                espera = limitador.registrarBusqueda(ip,
                        (perfil.group(1) + "/" + perfil.group(2)).toLowerCase(Locale.ROOT));
            }
        }
        if (espera == 0 && "GET".equals(pedido.getMethod()) && RANGOS_DE_PARTIDA.matcher(ruta).matches()) {
            nivel = "rangos";
            espera = limitador.intentar("r|" + ip, props.rangos());
        }
        if (espera == 0 && "GET".equals(pedido.getMethod()) && LEADERBOARD.matcher(ruta).matches()) {
            nivel = "leaderboard";
            espera = limitador.intentar("l|" + ip, props.leaderboard());
        }
        if (espera == 0 && ("GET".equals(pedido.getMethod()) || "HEAD".equals(pedido.getMethod()))
                && ESTADISTICAS_DE_CAMPEON.matcher(ruta).matches()) {
            nivel = "campeones";
            espera = limitador.intentar("c|" + ip, props.campeones());
        }
        Matcher enumerable = LECTURA_SIN_RIOT.matcher(ruta);
        if (espera == 0 && "GET".equals(pedido.getMethod()) && enumerable.matches()) {
            nivel = "enumeracion";
            espera = limitador.registrarBusqueda(ip, (enumerable.group(1) + "/" + enumerable.group(2)).toLowerCase(Locale.ROOT));
        }
        if (espera > 0) {
            metricas.counter("genlol.limites.rechazos", "nivel", nivel).increment();
            rechazar(pedido, respuesta, espera);
            return;
        }
        cadena.doFilter(pedido, respuesta);
    }

    private void rechazar(HttpServletRequest pedido, HttpServletResponse respuesta, long segundos) throws IOException {
        respuesta.setStatus(429);
        respuesta.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(segundos));
        respuesta.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        // El filtro corta antes del CORS de MVC: sin estas cabeceras el navegador vería un error de red.
        String origen = pedido.getHeader(HttpHeaders.ORIGIN);
        if (origen != null && origenes.contains(origen)) {
            respuesta.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origen);
            respuesta.setHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.RETRY_AFTER);
            respuesta.addHeader(HttpHeaders.VARY, HttpHeaders.ORIGIN);
        }
        respuesta.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        respuesta.setCharacterEncoding("UTF-8");
        respuesta.getWriter().write(CUERPO);
    }
}
