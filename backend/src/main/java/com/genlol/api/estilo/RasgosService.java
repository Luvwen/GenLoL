package com.genlol.api.estilo;

import java.util.LinkedHashMap;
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

    /**
     * Punto único de decisión sobre quién se clasifica. Cuando exista la vía de baja (KAN-26), los
     * Perfiles dados de baja se excluyen acá ({@code perfilId}) y se ven igual que "sin datos".
     */
    private static boolean clasificable(MediasRepositorio.Participante p) {
        return p.clasificable() && p.rol() != null && !p.valores().isEmpty();
    }
}
