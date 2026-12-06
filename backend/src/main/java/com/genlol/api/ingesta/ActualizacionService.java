package com.genlol.api.ingesta;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

/**
 * Actualización a demanda de un Perfil ya importado (KAN-14): trae sus Partidas nuevas.
 *
 * <ul>
 *   <li>Solo Perfiles existentes: se buscan en la base, sin llamar a Riot.</li>
 *   <li>Cooldown por Perfil en la base: la reserva es un UPDATE condicional, así que entre
 *       peticiones simultáneas pasa una sola y sobrevive a reinicios.</li>
 *   <li>Éxito → cooldown normal (5 min); fallo → cooldown corto (1 min).</li>
 *   <li>Sin jobs ni workers: todo ocurre dentro de la petición.</li>
 * </ul>
 */
@Service
public class ActualizacionService {

    private static final Logger log = LoggerFactory.getLogger(ActualizacionService.class);

    public record Resultado(int partidasNuevas, Instant proximaActualizacion) {
    }

    private final IngestaRepositorio repositorio;
    private final ImportacionService importacion;
    private final IngestaProperties props;
    private final TopeGlobal tope;

    @Autowired
    public ActualizacionService(IngestaRepositorio repositorio, ImportacionService importacion, IngestaProperties props) {
        this(repositorio, importacion, props, Clock.systemUTC());
    }

    ActualizacionService(IngestaRepositorio repositorio, ImportacionService importacion, IngestaProperties props,
            Clock reloj) {
        this.repositorio = repositorio;
        this.importacion = importacion;
        this.props = props;
        this.tope = new TopeGlobal(props.actualizacionesPorMinuto(), reloj);
    }

    /**
     * @throws IngestaException.PerfilNoEncontrado si no hay un Perfil importado con ese Riot ID
     * @throws IngestaException.EnEspera durante el cooldown o con el tope global lleno (sin llamar a Riot)
     * @throws IngestaException.Reintentable si Riot o la base fallan; queda el cooldown corto
     */
    public Resultado actualizar(Plataforma plataforma, RiotId riotId) {
        try {
            var perfil = repositorio.perfilPorRiotId(plataforma.codigo(), riotId.nombre(), riotId.etiqueta())
                    .orElseThrow(IngestaException.PerfilNoEncontrado::new);

            if (!repositorio.reservarActualizacion(perfil.id(), props.cooldown())) {
                throw new IngestaException.EnEspera(repositorio.segundosParaActualizar(perfil.id()));
            }
            long espera = tope.tomar();
            if (espera > 0) {
                liberar(perfil.id());
                throw new IngestaException.EnEspera(espera);
            }
            return importar(perfil, plataforma);
        } catch (DataAccessException | TransactionException e) {
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.BASE,
                    "Error al actualizar, reintentar más tarde", e);
        }
    }

    private Resultado importar(IngestaRepositorio.PerfilParaActualizar perfil, Plataforma plataforma) {
        try {
            // Si la importación inicial se cortó (sin última Actualización), se traen las más nuevas.
            Optional<Instant> desde = perfil.ultimaActualizacion() == null
                    ? Optional.empty() : repositorio.inicioUltimaPartida(perfil.id());
            Plataforma dePerfil = Plataforma.desdeCodigo(perfil.regionCodigo()).orElse(plataforma);
            int nuevas = importacion.importarNuevas(perfil.puuid(), dePerfil, desde.orElse(null));
            Instant proxima = repositorio.marcarActualizado(perfil.id(), props.cooldown());
            return new Resultado(nuevas, proxima);
        } catch (RuntimeException e) {
            try {
                repositorio.aplicarCooldownDeFallo(perfil.id(), props.cooldownFallo());
            } catch (RuntimeException alAplicar) {
                // Si la base tampoco responde, queda la reserva de 5 min: más largo, pero seguro.
                log.warn("No se pudo aplicar el cooldown corto tras un fallo");
            }
            throw e;
        }
    }

    /** El tope global rechazó la petición: se devuelve la reserva sin castigar al Perfil. */
    private void liberar(long perfilId) {
        repositorio.aplicarCooldownDeFallo(perfilId, java.time.Duration.ZERO);
    }
}
