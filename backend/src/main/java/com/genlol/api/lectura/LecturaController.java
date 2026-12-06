package com.genlol.api.lectura;

import java.util.regex.Pattern;

import com.genlol.api.ingesta.IngestaException;
import com.genlol.api.ingesta.ImportacionService;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;
import com.genlol.api.web.ParametroInvalidoException;

import org.springframework.http.CacheControl;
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

    private final LecturaRepositorio repositorio;
    private final ImportacionService importacion;

    LecturaController(LecturaRepositorio repositorio, ImportacionService importacion) {
        this.repositorio = repositorio;
        this.importacion = importacion;
    }

    /**
     * {@code GET /perfiles/la2/Nombre-TAG}: el Perfil y la primera página de su historial. Si el
     * Perfil no está guardado, lo importa (KAN-13); si ya está, no consulta a Riot.
     */
    @GetMapping("/perfiles/{region}/{riotId}")
    ResponseEntity<Respuestas.Perfil> perfil(@PathVariable String region, @PathVariable String riotId) {
        Plataforma plataforma = plataforma(region);
        RiotId id = RiotId.parsearRuta(riotId);
        var perfil = repositorio.perfil(plataforma.codigo(), id.nombre(), id.etiqueta())
                .or(() -> repositorio.perfil(importacion.importarPrimeraVez(id, plataforma).perfilId()))
                .orElseThrow(IngestaException.PerfilNoEncontrado::new);
        return sinCache(new Respuestas.Perfil(perfil.nombre(), perfil.etiqueta(), perfil.region(),
                perfil.ultimaActualizacion(), perfil.proximaActualizacion(),
                repositorio.historial(perfil.id(), Paginado.primera())));
    }

    /** {@code GET /perfiles/la2/Nombre-TAG/partidas?pagina=0&tamano=20}: historial de un Perfil ya guardado. */
    @GetMapping("/perfiles/{region}/{riotId}/partidas")
    ResponseEntity<Respuestas.Pagina<Respuestas.PartidaResumen>> historial(@PathVariable String region,
            @PathVariable String riotId, @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + Paginado.TAMANO_POR_DEFECTO) int tamano) {
        Paginado paginado = new Paginado(pagina, tamano);
        Plataforma plataforma = plataforma(region);
        RiotId id = RiotId.parsearRuta(riotId);
        var perfil = repositorio.perfil(plataforma.codigo(), id.nombre(), id.etiqueta())
                .orElseThrow(IngestaException.PerfilNoEncontrado::new);
        return sinCache(repositorio.historial(perfil.id(), paginado));
    }

    /** {@code GET /partidas/LA2_123}: detalle con Participantes, Nota, Puesto y Desglose. */
    @GetMapping("/partidas/{id}")
    ResponseEntity<Respuestas.Partida> partida(@PathVariable String id) {
        if (!ID_PARTIDA.matcher(id).matches()) {
            throw new ParametroInvalidoException("Id de Partida inválido");
        }
        return sinCache(repositorio.partida(id).orElseThrow(PartidaNoEncontradaException::new));
    }

    private static Plataforma plataforma(String region) {
        return Plataforma.desdeCodigo(region).orElseThrow(() -> new ParametroInvalidoException("Región desconocida"));
    }

    /** Los datos cambian con cada Actualización o recálculo: el navegador no los guarda. */
    private static <T> ResponseEntity<T> sinCache(T cuerpo) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(cuerpo);
    }
}
