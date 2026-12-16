package com.genlol.api.ingesta;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.genlol.api.benchmark.BenchmarkService;
import com.genlol.api.estilo.RasgosService;
import com.genlol.api.evaluacion.EvaluacionService;
import com.genlol.api.riot.CronologiaRiot;
import com.genlol.api.riot.CuentaRiot;
import com.genlol.api.riot.InvocadorRiot;
import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RangoRiot;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;
import com.genlol.api.riot.RiotId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Importación inicial de un Perfil: resolver el Riot ID, crear el Perfil y guardar sus últimas
 * Partidas. Cada Partida se guarda en su propia transacción (nunca queda a medias) y de forma
 * idempotente (upsert por id de Riot), así que una importación cortada se puede repetir.
 *
 * <p>Un Perfil ya importado (con última Actualización) no se reimporta: traer Partidas nuevas es
 * la Actualización a demanda (KAN-14). Si la importación anterior se cortó, se completa.
 *
 * <p>El cupo de importaciones simultáneas y la deduplicación por PUUID son por instancia de la
 * API (en dev hay una sola); con varias instancias, la idempotencia de la base evita duplicados.
 */
@Service
public class ImportacionService {

    private static final Logger log = LoggerFactory.getLogger(ImportacionService.class);

    public record Resultado(long perfilId, boolean yaImportado, int partidasNuevas) {
    }

    private final RiotClient riot;
    private final IngestaRepositorio repositorio;
    private final EvaluacionService evaluacion;
    private final RasgosService rasgos;
    private final BenchmarkService benchmarks;
    private final TransactionTemplate tx;
    private final IngestaProperties props;
    private final Semaphore cupos;
    private final CacheNoEncontrados noEncontrados;
    /** Importaciones en curso por PUUID: una segunda búsqueda del mismo Perfil espera a la primera. */
    private final ConcurrentHashMap<String, CompletableFuture<Resultado>> enCurso = new ConcurrentHashMap<>();

    @Autowired
    public ImportacionService(RiotClient riot, IngestaRepositorio repositorio, EvaluacionService evaluacion,
            RasgosService rasgos, BenchmarkService benchmarks, TransactionTemplate tx, IngestaProperties props) {
        this(riot, repositorio, evaluacion, rasgos, benchmarks, tx, props, Clock.systemUTC());
    }

    ImportacionService(RiotClient riot, IngestaRepositorio repositorio, EvaluacionService evaluacion,
            RasgosService rasgos, BenchmarkService benchmarks, TransactionTemplate tx, IngestaProperties props, Clock reloj) {
        this.riot = riot;
        this.repositorio = repositorio;
        this.evaluacion = evaluacion;
        this.rasgos = rasgos;
        this.benchmarks = benchmarks;
        this.tx = tx;
        this.props = props;
        this.cupos = new Semaphore(props.importacionesSimultaneas(), true);
        this.noEncontrados = new CacheNoEncontrados(props.ttlNoEncontrado(), reloj);
    }

    /**
     * @throws IngestaException.PerfilNoEncontrado si el Riot ID no existe (no se guarda nada)
     * @throws IngestaException.Reintentable si Riot o la base fallan, o no hay cupo; lo guardado se conserva
     */
    public Resultado importarPrimeraVez(RiotId riotId, Plataforma plataforma) {
        if (noEncontrados.contiene(riotId, plataforma)) {
            throw new IngestaException.PerfilNoEncontrado();
        }
        CuentaRiot cuenta;
        try {
            cuenta = riot.cuentaPorRiotId(riotId, plataforma);
        } catch (RiotException.NoEncontrado e) {
            noEncontrados.agregar(riotId, plataforma);
            throw new IngestaException.PerfilNoEncontrado();
        } catch (RiotException e) {
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.RIOT, "No se pudo consultar a Riot, reintentar más tarde", e);
        }

        CompletableFuture<Resultado> propia = new CompletableFuture<>();
        CompletableFuture<Resultado> otra = enCurso.putIfAbsent(cuenta.puuid(), propia);
        if (otra != null) {
            return esperar(otra);
        }
        try {
            Resultado resultado = importar(cuenta, riotId, plataforma);
            propia.complete(resultado);
            return resultado;
        } catch (RuntimeException | Error e) {
            propia.completeExceptionally(e);
            throw e;
        } finally {
            enCurso.remove(cuenta.puuid(), propia);
        }
    }

    private Resultado importar(CuentaRiot cuenta, RiotId riotId, Plataforma plataforma) {
        // Riot ID canónico (mayúsculas como las tiene Riot); lo escrito por el usuario solo si falta.
        String nombre = cuenta.gameName() == null || cuenta.gameName().isBlank() ? riotId.nombre() : cuenta.gameName();
        String etiqueta = cuenta.tagLine() == null || cuenta.tagLine().isBlank() ? riotId.etiqueta() : cuenta.tagLine();
        try {
            var existente = repositorio.perfilPorPuuid(cuenta.puuid());
            if (existente.isPresent() && existente.get().ultimaActualizacion() != null) {
                // Ya importado: solo se refresca el Riot ID. La región pedida no se aplica: cualquiera
                // podría mudar el Perfil buscándolo con otra región.
                long id = existente.get().id();
                tx.executeWithoutResult(s -> repositorio.actualizarRiotId(id, nombre, etiqueta));
                // El ícono y el nivel se piden a la plataforma guardada del Perfil (KAN-56).
                Plataforma.desdeCodigo(existente.get().region())
                        .ifPresent(guardada -> registrarInvocador(id, cuenta.puuid(), guardada));
                return new Resultado(existente.get().id(), true, 0);
            }

            if (!tomarCupo()) {
                throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.OCUPADO, "Hay muchas importaciones en curso, reintentar en unos segundos", null);
            }
            try {
                long perfilId = tx.execute(s -> repositorio.guardarPerfilBuscado(cuenta.puuid(), plataforma.codigo(),
                        nombre, etiqueta));
                // El rango va antes de las Partidas: los benchmarks (KAN-81) toman el tier del Perfil
                // buscado al guardar cada Partida, y en la primera importación aún no hay otro registro.
                registrarRango(perfilId, cuenta.puuid(), plataforma);
                int nuevas = importarPartidas(perfilId, cuenta.puuid(), plataforma, false);
                registrarInvocador(perfilId, cuenta.puuid(), plataforma);
                tx.executeWithoutResult(s -> repositorio.marcarActualizado(perfilId, props.cooldown()));
                return new Resultado(perfilId, false, nuevas);
            } finally {
                cupos.release();
            }
        } catch (DataAccessException | TransactionException e) {
            // TransactionException: no se pudo abrir la transacción (sin conexión, pool agotado).
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.BASE, "Error al guardar la importación, reintentar más tarde", e);
        }
    }

    /**
     * Importa las Partidas del Perfil que aún no están guardadas, entre sus últimas 20, con el mismo
     * cupo y las mismas garantías que la importación inicial. Lo usa la Actualización a demanda
     * (KAN-14); no toca la última Actualización del Perfil. Si se corta a mitad con Partidas ya
     * guardadas, registra el rango antes de propagar el error (KAN-78); si termina, el llamador
     * lo registra una sola vez.
     *
     * <p>No se filtra por fecha ({@code startTime}): la Partida más nueva guardada puede haber
     * entrado por otro Perfil, o una importación cortada puede haber guardado solo las más nuevas.
     * Comparar contra lo guardado completa esos huecos.
     */
    int importarNuevas(long perfilId, String puuid, Plataforma plataforma) {
        if (!tomarCupo()) {
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.OCUPADO,
                    "Hay muchas importaciones en curso, reintentar en unos segundos", null);
        }
        try {
            return importarPartidas(perfilId, puuid, plataforma, true);
        } catch (DataAccessException | TransactionException e) {
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.BASE,
                    "Error al guardar la importación, reintentar más tarde", e);
        } finally {
            cupos.release();
        }
    }

    /**
     * Rango actual del Perfil buscado (League-v4, KAN-39): una llamada por búsqueda o Actualización,
     * nunca para los demás Participantes. Si Riot o la base fallan, la búsqueda sigue: queda el
     * último rango registrado.
     */
    void registrarRango(long perfilId, String puuid, Plataforma plataforma) {
        List<RangoRiot> entradas;
        try {
            entradas = riot.rangos(puuid, plataforma);
        } catch (RiotException.NoEncontrado e) {
            return;
        } catch (RiotException e) {
            log.warn("Rango no disponible: Riot falló, queda el último registrado");
            return;
        }
        try {
            tx.executeWithoutResult(s -> MapeoRango.mapear(entradas).forEach(r -> repositorio.registrarRango(perfilId, r)));
        } catch (DataAccessException | TransactionException e) {
            log.warn("No se pudo guardar el rango, queda el último registrado");
        }
    }

    /** Tope del nivel de invocador razonable (el del ícono está en {@link InvocadorRiot#ICONO_MAXIMO}). */
    static final long NIVEL_MAXIMO = 10_000;

    /**
     * Ícono y nivel actuales del Perfil buscado (Summoner-v4, KAN-56), como máximo una vez por
     * ventana y Perfil. Si Riot o la base fallan, la búsqueda sigue con el ícono guardado: un valor
     * faltante o fuera de rango nunca pisa uno válido.
     */
    void registrarInvocador(long perfilId, String puuid, Plataforma plataforma) {
        try {
            if (!Boolean.TRUE.equals(tx.execute(s -> repositorio.reservarConsultaInvocador(perfilId, props.ventanaInvocador())))) {
                return;
            }
        } catch (DataAccessException | TransactionException e) {
            log.warn("No se pudo reservar la consulta del invocador, queda el ícono guardado");
            return;
        }
        InvocadorRiot invocador;
        try {
            invocador = riot.invocador(puuid, plataforma);
        } catch (RiotException.NoEncontrado e) {
            return;
        } catch (RiotException e) {
            log.warn("Invocador no disponible: Riot falló, queda el ícono guardado");
            return;
        }
        if (invocador == null) {
            return;
        }
        Integer icono = invocador.iconoValido();
        Integer nivel = enRango(invocador.summonerLevel(), 1, NIVEL_MAXIMO);
        if (icono == null && nivel == null) {
            return;
        }
        try {
            tx.executeWithoutResult(s -> repositorio.guardarInvocador(perfilId, icono, nivel));
        } catch (DataAccessException | TransactionException e) {
            log.warn("No se pudo guardar el invocador, queda el ícono guardado");
        }
    }

    private static Integer enRango(Long valor, long minimo, long maximo) {
        return valor != null && valor >= minimo && valor <= maximo ? valor.intValue() : null;
    }

    private int importarPartidas(long perfilId, String puuid, Plataforma plataforma, boolean registrarRangoSiSeCorta) {
        List<String> ids;
        try {
            ids = riot.idsDePartidas(puuid, plataforma, 0, props.partidasIniciales());
        } catch (RiotException e) {
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.RIOT, "Riot no devolvió las Partidas, reintentar más tarde", e);
        }
        Set<String> guardadas = repositorio.partidasGuardadas(ids);
        int nuevas = 0;
        boolean conCronologia = true;
        try {
            for (String id : MapeoPartida.pendientes(ids, guardadas)) {
                PartidaRiot detalle;
                try {
                    detalle = riot.partida(id, plataforma);
                } catch (RiotException.NoEncontrado e) {
                    // Riot lista la Partida pero no tiene el detalle: se omite para no cortar cada vez.
                    log.warn("Partida {} omitida: Riot no tiene el detalle", id);
                    continue;
                } catch (RiotException e) {
                    throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.RIOT, "Riot falló durante la importación, reintentar más tarde", e);
                }
                Optional<PartidaImportada> partida = MapeoPartida.mapear(id, plataforma, detalle);
                if (partida.isEmpty()) {
                    log.warn("Partida {} descartada: datos de Riot inválidos", id);
                    continue;
                }
                Map<String, OrdenDeBuild> ordenes = Map.of();
                if (conCronologia) {
                    try {
                        ordenes = ordenes(id, plataforma);
                    } catch (RiotException.NoDisponible | RiotException.ClaveInvalida e) {
                        // Cuota agotada o Riot caído: lo que quede se usa para las Partidas. Las que entren
                        // sin orden quedan pendientes para el backfill. Con la key rechazada se guarda esta,
                        // y la siguiente Partida corta la importación.
                        log.warn("Cronología no disponible ({}): las Partidas que faltan se guardan sin orden de compra",
                                e.getClass().getSimpleName());
                        conCronologia = false;
                    }
                }
                if (guardar(partida.get().conOrdenes(ordenes))) {
                    nuevas++;
                }
            }
        } catch (RuntimeException e) {
            // Importación cortada (Riot, base): las Partidas ya guardadas quedan con su snapshot de
            // rango, sin otra llamada a League-v4 en este flujo (el llamador no llega a registrarlo).
            // En la importación inicial el rango ya se registró antes de las Partidas.
            if (nuevas > 0 && registrarRangoSiSeCorta) {
                try {
                    registrarRango(perfilId, puuid, plataforma);
                } catch (RuntimeException r) {
                    e.addSuppressed(r); // el motivo del corte manda
                }
            }
            throw e;
        }
        return nuevas;
    }

    /**
     * Orden de compra y habilidades de una Partida (KAN-69). Vacío si Riot no tiene la cronología o no
     * sirve: la Partida se guarda igual.
     *
     * @throws RiotException.NoDisponible  si no conviene seguir pidiendo cronologías
     * @throws RiotException.ClaveInvalida ídem
     */
    private Map<String, OrdenDeBuild> ordenes(String id, Plataforma plataforma) {
        CronologiaRiot cronologia;
        try {
            cronologia = riot.cronologia(id, plataforma);
        } catch (RiotException.NoEncontrado | RiotException.SolicitudRechazada | RiotException.RespuestaInvalida e) {
            log.info("Partida {} sin orden de compra: Riot no tiene la cronología o no sirve", id);
            return Map.of();
        }
        Map<String, OrdenDeBuild> ordenes = OrdenDeBuild.de(id, cronologia);
        if (ordenes.isEmpty()) {
            log.warn("Partida {} sin orden de compra: cronología de Riot inválida", id);
        }
        return ordenes;
    }

    /** Guarda una Partida; reintenta una vez ante un error transitorio (deadlock, timeout). */
    private boolean guardar(PartidaImportada partida) {
        for (int intento = 1; ; intento++) {
            try {
                // Se evalúa en la misma transacción: no quedan Partidas guardadas sin su Nota. Las
                // medias de los rasgos de estilo (KAN-29) y los benchmarks (KAN-81) también: nunca cuentan una Partida a medias.
                return Boolean.TRUE.equals(tx.execute(s -> repositorio.guardarPartida(partida)
                        .map(id -> {
                            evaluacion.evaluar(id);
                            rasgos.acumular(id);
                            benchmarks.acumular(id);
                            return true;
                        })
                        .orElse(false)));
            } catch (DataIntegrityViolationException e) {
                // La base rechazó la Partida (p. ej. cantidad de Participantes): se descarta entera.
                log.warn("Partida {} descartada: no cumple las reglas del modelo", partida.riotId());
                return false;
            } catch (TransientDataAccessException e) {   // incluye deadlocks y timeouts de lock
                if (intento >= 2) {
                    throw e;
                }
                log.warn("Partida {}: error transitorio al guardar, reintentando", partida.riotId());
            }
        }
    }

    private Resultado esperar(CompletableFuture<Resultado> otra) {
        try {
            return otra.get(props.esperaPorTurno().toMillis() + 60_000, TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IngestaException ingesta) {
                throw ingesta;
            }
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.BASE, "La importación en curso falló, reintentar más tarde", e.getCause());
        } catch (TimeoutException e) {
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.OCUPADO, "La importación sigue en curso, reintentar en unos segundos", null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IngestaException.Reintentable(IngestaException.Reintentable.Motivo.OCUPADO, "Importación interrumpida", e);
        }
    }

    private boolean tomarCupo() {
        try {
            return cupos.tryAcquire(props.esperaPorTurno().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
