package com.genlol.api.campeones;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.genlol.api.apex.ReceptorDePartidas;
import com.genlol.api.ingesta.PartidaParaMuestra;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Muestra Apex (KAN-111, ADR 0008): guarda las Partidas de Solo/Duo que el ciclo del Resumen Apex ya descargó, con
 * sus 10 participantes, sin PUUID ni Riot ID.
 * <ul>
 *   <li>Solo Ranked Solo/Duo sin Remake y con 10 participantes válidos; las que ya están se omiten.</li>
 *   <li>La región es la de la Partida (prefijo de su id), no la del jugador del ciclo: se usa al guardar, para
 *       los tiers y para la cronología. Sin una Plataforma conocida del mismo cluster, la Partida se omite.</li>
 *   <li>Una cronología por Partida nueva, a baja prioridad, sin esperas ni reintentos. Sin cupo, un 429, el
 *       circuito abierto o la clave inválida cortan las cronologías del ciclo; otro error solo afecta a esa
 *       Partida. En todos los casos la Partida se guarda, con habilidades y compras nulas, y no se completa
 *       después.</li>
 *   <li>Con la muestra en su tope de Partidas o la base en su tope de tamaño no se guarda ni se pide nada. No se
 *       borra nada.</li>
 * </ul>
 * Los logs llevan región, contadores y tipo de error: nunca un PUUID, un id de Partida ni un mensaje de la base.
 */
@Service
class MuestraApexService implements ReceptorDePartidas {

    private static final Logger log = LoggerFactory.getLogger(MuestraApexService.class);
    private static final Pattern PARCHE = Pattern.compile("^(\\d{1,3}\\.\\d{1,3})(\\.|$)");

    private record Candidata(String id, Plataforma region, PartidaParaMuestra.Partida partida) {
    }

    /** Lo que pasó en un ciclo, para el log. */
    private static final class Resumen {
        private int guardadas;
        private int sinCronologia;
        private int fallas;
        private final Set<String> errores = new TreeSet<>();

        void error(Exception e) {
            errores.add(e.getClass().getSimpleName());
        }
    }

    private final MuestraRepositorio repositorio;
    private final RiotClient riot;
    private final MuestraProperties props;
    private final AtomicBoolean avisadoLleno = new AtomicBoolean();

    MuestraApexService(MuestraRepositorio repositorio, RiotClient riot, MuestraProperties props) {
        this.repositorio = repositorio;
        this.riot = riot;
        this.props = props;
    }

    /** Nunca lanza. */
    @Override
    public void recibir(Plataforma region, List<Descargada> partidas, boolean completo) {
        if (!props.habilitado()) {
            return;
        }
        Resumen resumen = new Resumen();
        try {
            guardar(region, partidas, completo, resumen);
        } catch (RuntimeException e) {
            resumen.fallas++;
            resumen.error(e);
        }
        if (resumen.fallas > 0 || !resumen.errores.isEmpty()) {
            log.warn("Muestra Apex con errores: región={} guardadas={} sin cronología={} fallas={} errores={}",
                    region.codigo(), resumen.guardadas, resumen.sinCronologia, resumen.fallas, resumen.errores);
        } else if (resumen.guardadas > 0) {
            log.info("Muestra Apex: región={} guardadas={} sin cronología={}", region.codigo(), resumen.guardadas,
                    resumen.sinCronologia);
        }
    }

    private void guardar(Plataforma region, List<Descargada> descargadas, boolean completo, Resumen resumen) {
        Map<String, Candidata> candidatas = new LinkedHashMap<>();
        for (Descargada d : descargadas) {
            try {
                regionDeLaPartida(d.id(), region).ifPresent(suya -> PartidaParaMuestra.soloDuo(d.id(), suya, d.partida())
                        .ifPresent(p -> candidatas.putIfAbsent(d.id(), new Candidata(d.id(), suya, p))));
            } catch (RuntimeException e) {
                resumen.fallas++;
                resumen.error(e);
            }
        }
        if (candidatas.isEmpty() || !hayLugar()) {
            return;
        }
        repositorio.existentes(candidatas.keySet()).forEach(candidatas::remove);
        boolean pedirCronologias = completo;
        for (Candidata candidata : candidatas.values()) {
            try {
                if (!hayLugar()) {
                    return;
                }
                Map<String, PartidaParaMuestra.Build> builds = Map.of();
                if (pedirCronologias) {
                    try {
                        var cronologia = riot.cronologiaSiHayCupo(candidata.id(), candidata.region());
                        if (cronologia.isEmpty()) {
                            pedirCronologias = false;
                        } else {
                            builds = PartidaParaMuestra.builds(candidata.id(), cronologia.get());
                        }
                    } catch (RiotException.NoDisponible e) {
                        pedirCronologias = !e.frenado();    // 429 o circuito abierto cortan; 5xx e inválida siguen
                        resumen.error(e);
                    } catch (RiotException.ClaveInvalida e) {
                        pedirCronologias = false;
                        resumen.error(e);
                    } catch (RuntimeException e) {
                        resumen.error(e);
                    }
                }
                guardar(candidata, builds, resumen);
            } catch (RuntimeException e) {
                resumen.fallas++;
                resumen.error(e);
            }
        }
    }

    private void guardar(Candidata candidata, Map<String, PartidaParaMuestra.Build> builds, Resumen resumen) {
        PartidaParaMuestra.Partida partida = candidata.partida();
        Map<String, String> tiers = repositorio.tiers(candidata.region().codigo(),
                partida.participantes().stream().map(PartidaParaMuestra.Participante::puuid).toList());
        List<MuestraRepositorio.Fila> filas = new ArrayList<>(partida.participantes().size());
        for (PartidaParaMuestra.Participante p : partida.participantes()) {
            filas.add(new MuestraRepositorio.Fila(p, tiers.get(p.puuid()), builds.get(p.puuid())));
        }
        var guardado = repositorio.guardar(candidata.id(), candidata.region().codigo(),
                LocalDate.ofInstant(partida.inicio(), ZoneOffset.UTC), parche(partida.version()), partida.baneos(),
                filas, props.maximoPartidas());
        if (guardado == MuestraRepositorio.Guardado.GUARDADA) {
            resumen.guardadas++;
            if (builds.isEmpty()) {
                resumen.sinCronologia++;
            }
        } else if (guardado == MuestraRepositorio.Guardado.LLENA) {
            avisarLleno();
        }
    }

    /** "LA1_123" → LA1; vacío si el prefijo no es una Plataforma o su Match-v5 es de otro cluster que el ciclo. */
    private static Optional<Plataforma> regionDeLaPartida(String id, Plataforma ciclo) {
        int separador = id.indexOf('_');
        return Plataforma.desdeCodigo(separador < 0 ? null : id.substring(0, separador))
                .filter(p -> p.clusterPartidas() == ciclo.clusterPartidas());
    }

    private boolean hayLugar() {
        if (repositorio.hayLugar(props.maximoPartidas(), props.maximoBase().toBytes())) {
            avisadoLleno.set(false);
            return true;
        }
        avisarLleno();
        return false;
    }

    /** Una sola vez mientras siga llena. */
    private void avisarLleno() {
        if (avisadoLleno.compareAndSet(false, true)) {
            log.warn("Muestra Apex llena (tope de partidas o de tamaño de la base): no se guardan más ni se borra nada");
        }
    }

    /** {@code gameVersion} "16.24.123.4567" → "16.24"; nulo si no tiene esa forma. */
    static String parche(String version) {
        Matcher m = PARCHE.matcher(version == null ? "" : version);
        return m.find() ? m.group(1) : null;
    }
}
