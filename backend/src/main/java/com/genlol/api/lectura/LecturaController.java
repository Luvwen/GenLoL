package com.genlol.api.lectura;

import java.util.List;
import java.util.regex.Pattern;

import com.genlol.api.estilo.RasgosService;
import com.genlol.api.ingesta.IngestaException;
import com.genlol.api.ingesta.ImportacionService;
import com.genlol.api.ingesta.RangosDePartidaService;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.genlol.api.web.ParametroInvalidoException;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

import org.springframework.http.CacheControl;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API REST de lectura (KAN-20). Los errores salen como problem+json desde {@code ErroresApi}: 400
 * parámetros inválidos, 404 inexistente, 502 Riot, 503 ocupado.
 */
@RestController
class LecturaController {

    /** Id de Partida de Riot: plataforma y número (p. ej. LA2_1234567890). */
    private static final Pattern ID_PARTIDA = Pattern.compile("[A-Z0-9]{2,5}_[0-9]{1,15}");
    /** Id numérico de personaje de Riot: entero positivo, sin ceros a la izquierda, acotado. */
    private static final Pattern CAMPEON = Pattern.compile("[1-9][0-9]{0,4}");

    private final LecturaRepositorio repositorio;
    private final DetallePartidaService detalle;
    private final ImportacionService importacion;
    private final RasgosService rasgos;
    private final RangosDePartidaService rangos;

    LecturaController(LecturaRepositorio repositorio, DetallePartidaService detalle, ImportacionService importacion,
            RasgosService rasgos, RangosDePartidaService rangos) {
        this.repositorio = repositorio;
        this.detalle = detalle;
        this.importacion = importacion;
        this.rasgos = rasgos;
        this.rangos = rangos;
    }

    /**
     * {@code GET /perfiles/la2/Nombre-TAG}: el Perfil y la primera página de su historial. Si el
     * Perfil no está guardado, lo importa (KAN-13); si ya está, no consulta a Riot.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "PERFIL_NO_ENCONTRADO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "502", description = "RIOT_NO_DISPONIBLE (con Retry-After)", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "SERVICIO_OCUPADO (con Retry-After)", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/perfiles/{region}/{riotId}")
    ResponseEntity<Respuestas.Perfil> perfil(@PathVariable String region, @PathVariable String riotId) {
        Plataforma plataforma = plataforma(region);
        RiotId id = RiotId.parsearRuta(riotId);
        var perfil = repositorio.perfil(plataforma.codigo(), id.nombre(), id.etiqueta())
                .or(() -> repositorio.perfil(importacion.importarPrimeraVez(id, plataforma).perfilId()))
                .orElseThrow(IngestaException.PerfilNoEncontrado::new);
        return sinCache(new Respuestas.Perfil(perfil.nombre(), perfil.etiqueta(), perfil.region(),
                perfil.ultimaActualizacion(), perfil.proximaActualizacion(),
                repositorio.historial(perfil.id(), Paginado.primera()), perfil.iconoId(), perfil.nivel(),
                repositorio.rangosActuales(perfil.id()), repositorio.rangosPorTemporada(perfil.id()),
                repositorio.formaReciente(perfil.id())));
    }

    /**
     * {@code GET /perfiles/la2/Nombre-TAG/partidas?pagina=0&tamano=20&cola=420&campeon=103&rol=MIDDLE}:
     * historial de un Perfil ya guardado, con filtros combinables (KAN-46). Máximo 20 por página.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "PERFIL_NO_ENCONTRADO (no importa: usar GET del Perfil)",
                    content = @Content(mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/perfiles/{region}/{riotId}/partidas")
    ResponseEntity<Respuestas.Pagina<Respuestas.PartidaResumen>> historial(@PathVariable String region,
            @PathVariable String riotId, @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + Paginado.TAMANO_POR_DEFECTO) int tamano,
            @RequestParam(required = false) String cola, @RequestParam(required = false) String campeon,
            @RequestParam(required = false) String rol) {
        Paginado paginado = new Paginado(pagina, tamano);
        FiltrosHistorial filtros = FiltrosHistorial.de(cola, campeon, rol);
        Plataforma plataforma = plataforma(region);
        RiotId id = RiotId.parsearRuta(riotId);
        var perfil = repositorio.perfil(plataforma.codigo(), id.nombre(), id.etiqueta())
                .orElseThrow(IngestaException.PerfilNoEncontrado::new);
        return sinCache(repositorio.historial(perfil.id(), paginado, filtros));
    }

    /**
     * {@code GET /perfiles/la2/Nombre-TAG/personajes/103/rasgos}: Fortalezas y Puntos débiles del
     * jugador con ese personaje, sobre todas sus Partidas de Solo/Duo y Flex de la temporada en curso, de
     * cualquier Rol, cada una contra la media de su Rol (KAN-32, KAN-86). No
     * importa: un Perfil no guardado da 404, como el historial.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK o DATOS_INSUFICIENTES (ninguna Partida de Solo/Duo o Flex con el personaje en la temporada)"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "PERFIL_NO_ENCONTRADO (no importa: usar GET del Perfil)",
                    content = @Content(mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/perfiles/{region}/{riotId}/personajes/{campeonId}/rasgos")
    ResponseEntity<Respuestas.RasgosPersonaje> rasgosDelPersonaje(@PathVariable String region,
            @PathVariable String riotId, @PathVariable String campeonId) {
        Plataforma plataforma = plataforma(region);
        RiotId id = RiotId.parsearRuta(riotId);
        if (!CAMPEON.matcher(campeonId).matches()) {
            throw new ParametroInvalidoException("Personaje inválido");
        }
        int campeon = Integer.parseInt(campeonId);
        var perfil = repositorio.perfil(plataforma.codigo(), id.nombre(), id.etiqueta())
                .orElseThrow(IngestaException.PerfilNoEncontrado::new);
        return sinCache(MapeoRasgos.aContrato(campeon, rasgos.dePersonaje(perfil.id(), campeon)));
    }

    /**
     * {@code GET /perfiles/la2/Nombre-TAG/resumen?cola=420}: campeones más jugados y "jugaste con" de
     * la temporada en curso (KAN-40). Sin {@code cola}, todas. No importa ni consulta a Riot.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "PERFIL_NO_ENCONTRADO (no importa: usar GET del Perfil)",
                    content = @Content(mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/perfiles/{region}/{riotId}/resumen")
    ResponseEntity<Respuestas.Resumen> resumen(@PathVariable String region, @PathVariable String riotId,
            @RequestParam(required = false) String cola) {
        Integer filtro = FiltrosResumen.colaResumen(cola);
        long perfil = perfilGuardado(region, riotId);
        return sinCache(new Respuestas.Resumen(repositorio.campeones(perfil, filtro), repositorio.jugasteCon(perfil, filtro)));
    }

    /**
     * {@code GET /perfiles/la2/Nombre-TAG/lp?cola=420&dias=30}: serie de LP de Solo/Duo o Flex en los
     * últimos días (1, 7 o 30; por defecto Solo/Duo y 30). Sin registros: lista vacía. No consulta a Riot.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "PERFIL_NO_ENCONTRADO (no importa: usar GET del Perfil)",
                    content = @Content(mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/perfiles/{region}/{riotId}/lp")
    ResponseEntity<List<Respuestas.PuntoLp>> serieLp(@PathVariable String region, @PathVariable String riotId,
            @RequestParam(required = false) String cola,
            @RequestParam(defaultValue = "" + FiltrosResumen.DIAS_POR_DEFECTO) int dias) {
        int filtro = FiltrosResumen.colaRango(cola);
        int ventana = FiltrosResumen.dias(dias);
        return sinCache(repositorio.serieLp(perfilGuardado(region, riotId), filtro, ventana));
    }

    /** Id del Perfil ya importado; si no está, 404 (estos endpoints nunca importan). */
    private long perfilGuardado(String region, String riotId) {
        Plataforma plataforma = plataforma(region);
        RiotId id = RiotId.parsearRuta(riotId);
        return repositorio.perfil(plataforma.codigo(), id.nombre(), id.etiqueta())
                .orElseThrow(IngestaException.PerfilNoEncontrado::new).id();
    }

    /** {@code GET /partidas/LA2_123}: detalle con Participantes, Nota, Puesto y Desglose. */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "PARTIDA_NO_ENCONTRADA", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/partidas/{id}")
    ResponseEntity<Respuestas.Partida> partida(@PathVariable String id) {
        if (!ID_PARTIDA.matcher(id).matches()) {
            throw new ParametroInvalidoException("Id de Partida inválido");
        }
        return sinCache(detalle.partida(id).orElseThrow(PartidaNoEncontradaException::new));
    }

    /**
     * {@code GET /partidas/LA2_123/rangos}: rango Solo/Duo de los Participantes de una Partida guardada
     * (KAN-79), identificados por su Riot ID como en el detalle. Lo que no se pudo obtener va nulo.
     */
    @ApiResponses({
            @ApiResponse(responseCode = "200"),
            @ApiResponse(responseCode = "400", description = "PARAMETRO_INVALIDO", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "PARTIDA_NO_ENCONTRADA", content = @Content(
                    mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))})
    @GetMapping("/partidas/{id}/rangos")
    ResponseEntity<List<RangosDePartidaService.RangoParticipante>> rangosDePartida(@PathVariable String id) {
        if (!ID_PARTIDA.matcher(id).matches()) {
            throw new ParametroInvalidoException("Id de Partida inválido");
        }
        return sinCache(rangos.deLaPartida(id).orElseThrow(PartidaNoEncontradaException::new));
    }

    private static Plataforma plataforma(String region) {
        return Plataforma.desdeCodigo(region).orElseThrow(() -> new ParametroInvalidoException("Región desconocida"));
    }

    /** Los datos cambian con cada Actualización o recálculo: el navegador no los guarda. */
    private static <T> ResponseEntity<T> sinCache(T cuerpo) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(cuerpo);
    }
}
