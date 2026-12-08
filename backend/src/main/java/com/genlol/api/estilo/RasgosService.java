package com.genlol.api.estilo;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rasgos de estilo de un Participante (KAN-29): Fortalezas y Puntos débiles contra la media de su
 * personaje y Rol. La clasificación se calcula al leer (la media cambia con la base) desde la tabla
 * de medias, que se actualiza al guardar cada Partida: nunca se agrega sobre toda la base. La
 * consume el detalle de Partida (KAN-31). No influye en la Nota.
 */
@Service
public class RasgosService {

    private static final Pattern ID_PARTIDA = Pattern.compile("^[A-Z0-9]{2,5}_[0-9]{1,20}$");
    private static final Pattern PUUID = Pattern.compile("^[A-Za-z0-9_-]{1,78}$");

    private final MediasRepositorio repositorio;

    RasgosService(MediasRepositorio repositorio) {
        this.repositorio = repositorio;
    }

    /**
     * Suma a la tabla de medias los valores de una Partida recién guardada. Se une a la transacción
     * que guarda la Partida: si esa falla, las medias no cambian.
     */
    @Transactional
    public void acumular(long partidaId) {
        repositorio.acumular(partidaId);
    }

    /**
     * @return listas vacías si el Participante no existe, no es clasificable (cola no evaluable,
     *         Remake, Abandono, sin Rol) o no tiene valores (Partida anterior a V8)
     * @throws IllegalArgumentException si los ids no tienen un formato válido
     */
    @Transactional(readOnly = true)
    public RasgosDeEstilo de(String partidaRiotId, String puuid) {
        if (partidaRiotId == null || !ID_PARTIDA.matcher(partidaRiotId).matches()
                || puuid == null || !PUUID.matcher(puuid).matches()) {
            throw new IllegalArgumentException("Partida o Participante inválido");
        }
        return repositorio.participante(partidaRiotId, puuid)
                .filter(RasgosService::clasificable)
                .map(p -> Clasificador.clasificar(p.valores(), repositorio.medias(p.campeonId(), p.rol())))
                .orElse(RasgosDeEstilo.NINGUNO);
    }

    /**
     * Rasgos de todos los Participantes de una Partida (KAN-31), con un número fijo de consultas: una
     * de valores y una de medias, sin importar cuántos Participantes haya.
     *
     * @param partidaId id interno de la Partida
     * @return por id interno de Participante; los no clasificables quedan {@link RasgosDeEstilo#NINGUNO}
     */
    @Transactional(readOnly = true)
    public Map<Long, RasgosDeEstilo> dePartida(long partidaId) {
        Map<Long, MediasRepositorio.Participante> participantes = repositorio.participantesDePartida(partidaId);
        Map<MediasRepositorio.Clave, Map<Rasgo, Clasificador.Media>> medias =
                participantes.values().stream().anyMatch(RasgosService::clasificable)
                        ? repositorio.mediasDePartida(partidaId)
                        : Map.of();
        Map<Long, RasgosDeEstilo> salida = new LinkedHashMap<>();
        participantes.forEach((id, p) -> salida.put(id, clasificable(p)
                ? Clasificador.clasificar(p.valores(),
                        medias.getOrDefault(new MediasRepositorio.Clave(p.campeonId(), p.rol()), Map.of()))
                : RasgosDeEstilo.NINGUNO));
        return salida;
    }

    /** Partidas que se miran por personaje (las más recientes) y mínimo para mostrar algo (KAN-32). */
    static final int ULTIMAS_DEL_PERSONAJE = 20;
    static final int MINIMO_DEL_PERSONAJE = 5;

    /**
     * Rasgos de un jugador con un personaje (KAN-32): sus últimas {@value #ULTIMAS_DEL_PERSONAJE}
     * Partidas clasificables con él, solo del Rol que más jugó. Por rasgo, el valor es el promedio
     * simple de las Partidas que lo tienen y cuenta solo con al menos {@value #MINIMO_DEL_PERSONAJE};
     * se clasifica contra la media del personaje y Rol con las mismas reglas que por Partida. Solo el
     * estado actual: sin evolución.
     *
     * @param perfilId id interno del Perfil, ya resuelto por quien llama
     */
    @Transactional(readOnly = true)
    public RasgosDePersonaje dePersonaje(long perfilId, int campeonId) {
        List<MediasRepositorio.Participante> partidas = repositorio.ultimasDelPersonaje(perfilId, campeonId,
                ULTIMAS_DEL_PERSONAJE).stream().filter(RasgosService::clasificable).toList();
        if (partidas.size() < MINIMO_DEL_PERSONAJE) {
            return RasgosDePersonaje.INSUFICIENTES;
        }
        Map<Rasgo, Double> promedios = new EnumMap<>(Rasgo.class);
        for (Rasgo rasgo : Rasgo.values()) {
            double[] valores = partidas.stream().map(p -> p.valores().get(rasgo)).filter(v -> v != null)
                    .mapToDouble(Double::doubleValue).toArray();
            if (valores.length >= MINIMO_DEL_PERSONAJE) {
                promedios.put(rasgo, Arrays.stream(valores).average().orElseThrow());
            }
        }
        String rol = partidas.getFirst().rol();
        RasgosDeEstilo clasificados = Clasificador.clasificar(promedios, repositorio.medias(campeonId, rol));
        if (clasificados.estado() == RasgosDeEstilo.Estado.SIN_DATOS) {
            return RasgosDePersonaje.INSUFICIENTES;
        }
        return new RasgosDePersonaje(RasgosDePersonaje.Estado.OK, rol, partidas.size(), clasificados.fortalezas(),
                clasificados.puntosDebiles());
    }

    /**
     * Punto único de decisión sobre quién se clasifica. Cuando exista la vía de baja (KAN-26), los
     * Perfiles dados de baja se excluyen acá y se ven igual que "sin datos".
     */
    private static boolean clasificable(MediasRepositorio.Participante p) {
        return p.clasificable() && p.rol() != null && !p.valores().isEmpty();
    }
}
