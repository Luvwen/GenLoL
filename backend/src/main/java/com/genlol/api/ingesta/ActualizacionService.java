package com.genlol.api.ingesta;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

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
 *   <li>Solo Perfiles importados: se buscan en la base, sin llamar a Riot.</li>
 *   <li>Cooldown por Perfil en la base: la reserva es un UPDATE condicional, así que entre
 *       peticiones simultáneas pasa una sola y sobrevive a reinicios.</li>
 *   <li>Éxito → cooldown normal (5 min); fallo de Riot o de la base → cooldown corto (1 min);
 *       rechazo por saturación propia (tope global, cupo lleno) → se devuelve la reserva.</li>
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
     * @throws IngestaException.Reintentable si Riot o la base fallan, o si hay demasiadas importaciones
     */
    public Resultado actualizar(Plataforma plataforma, RiotId riotId) {
        IngestaRepositorio.PerfilParaActualizar perfil;
        try {
            perfil = repositorio.perfilPorRiotId(plataforma.codigo(), riotId.nombre(), riotId.etiqueta())
                    .orElseThrow(IngestaException.PerfilNoEncontrado::new);
            if (!repositorio.reservarActualizacion(perfil.id(), props.cooldown())) {
                throw new IngestaException.EnEspera(repositorio.segundosParaActualizar(perfil.id()));
            }
        } catch (DataAccessException | TransactionException e) {
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.BASE,
                    "Error al actualizar, reintentar más tarde", e);
        }
        long espera = tope.tomar();
        if (espera > 0) {
            fijarCooldown(perfil.id(), Duration.ZERO);
            throw new IngestaException.EnEspera(espera);
        }
        return importar(perfil, plataforma);
    }

    private Resultado importar(IngestaRepositorio.PerfilParaActualizar perfil, Plataforma plataforma) {
        try {
            int nuevas = importacion.importarNuevas(perfil.puuid(), plataforma);
            return new Resultado(nuevas, repositorio.marcarActualizado(perfil.id(), props.cooldown()));
        } catch (IngestaException.Reintentable e) {
            boolean saturado = e.motivo() == IngestaException.Reintentable.Motivo.OCUPADO;
            fijarCooldown(perfil.id(), saturado ? Duration.ZERO : props.cooldownFallo());
            throw e;
        } catch (DataAccessException | TransactionException e) {
            fijarCooldown(perfil.id(), props.cooldownFallo());
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.BASE,
                    "Error al actualizar, reintentar más tarde", e);
        } catch (RuntimeException | Error e) {
            fijarCooldown(perfil.id(), props.cooldownFallo());
            throw e;
        }
    }

    /**
     * Si la base no responde, queda la reserva de 5 min: más larga, pero segura (no martilla a
     * Riot). No reemplaza la respuesta original.
     */
    private void fijarCooldown(long perfilId, Duration cooldown) {
        try {
            repositorio.fijarCooldown(perfilId, cooldown);
        } catch (RuntimeException e) {
            log.warn("No se pudo ajustar el cooldown del Perfil tras un rechazo o fallo");
        }
    }
}
