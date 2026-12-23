package com.genlol.api.ingesta;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.genlol.api.riot.CronologiaRiot;
import com.genlol.api.riot.PartidaRiot;
import com.genlol.api.riot.Plataforma;

/**
 * Fachada de la ingesta para la Muestra Apex (KAN-111): expone lo mínimo de una Partida de Riot con las
 * mismas validaciones y el mismo parseo que la importación ({@link MapeoPartida}, {@link Equipamiento},
 * {@link Runas} y {@link OrdenDeBuild}). No guarda nada.
 */
public final class PartidaParaMuestra {

    private static final int COLA_SOLO_DUO = 420;
    private static final int PARTICIPANTES = 10;

    /**
     * @param puuid solo para cruzar con el snapshot y la cronología: quien lo recibe no lo guarda
     * @param rol   nulo si Riot no lo informa o no es un Rol conocido
     */
    public record Participante(String puuid, int campeonId, String rol, boolean gano, Integer hechizo1,
            Integer hechizo2, Integer estiloPrincipal, Integer estiloSecundario, List<Integer> runasPrincipales,
            List<Integer> runasSecundarias, List<Integer> fragmentos) {
    }

    /** @param baneos campeones baneados sin repetir (KAN-114); nula si no se sabe, vacía si nadie baneó */
    public record Partida(Instant inicio, String version, List<Integer> baneos, List<Participante> participantes) {
    }

    /** @param segundo desde el inicio de la Partida */
    public record Compra(int segundo, int itemId, boolean venta) {
    }

    /** Cada lista es nula si no vino o no cierra; vacía si no hubo eventos. */
    public record Build(List<Integer> habilidades, List<Compra> compras) {
    }

    private PartidaParaMuestra() {
    }

    /**
     * La Partida si sirve para la muestra: la pedida, de Ranked Solo/Duo, sin Remake y con exactamente
     * 10 Participantes válidos. Vacío en cualquier otro caso.
     */
    public static Optional<Partida> soloDuo(String id, Plataforma plataforma, PartidaRiot riot) {
        if (riot == null || riot.info() == null || riot.info().participants() == null
                || riot.info().participants().size() != PARTICIPANTES
                || riot.info().participants().stream().anyMatch(Objects::isNull)) {
            return Optional.empty();
        }
        return MapeoPartida.mapear(id, plataforma, riot)
                .filter(p -> p.colaId() == COLA_SOLO_DUO && !p.esRemake() && p.jugadores().size() == PARTICIPANTES)
                .map(p -> new Partida(p.inicio(), p.versionJuego(), p.baneos(), p.jugadores().stream()
                        .map(PartidaParaMuestra::participante).toList()));
    }

    /** Habilidades y compras de cada Participante, por PUUID. Vacío si la cronología no sirve. */
    public static Map<String, Build> builds(String id, CronologiaRiot cronologia) {
        Map<String, Build> builds = new HashMap<>();
        OrdenDeBuild.de(id, cronologia).forEach((puuid, orden) -> builds.put(puuid, new Build(orden.habilidades(),
                orden.compras() == null ? null : orden.compras().stream()
                        .map(e -> new Compra(e.segundo(), e.itemId(), e.venta())).toList())));
        return builds;
    }

    private static Participante participante(PartidaImportada.Jugador j) {
        Equipamiento e = j.equipamiento();
        Runas r = e.runas();
        return new Participante(j.puuid(), j.campeonId(), j.rol(), j.gano(), e.hechizo1(), e.hechizo2(),
                r.estiloPrincipal(), e.estiloSecundario(), r.principales(), r.secundarias(), r.fragmentos());
    }
}
