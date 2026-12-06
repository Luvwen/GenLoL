package com.genlol.api.estilo;

import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rasgos de estilo de un Participante (KAN-29): Fortalezas y Puntos débiles contra la media de su
 * personaje y Rol. La clasificación se calcula al leer (la media cambia con la base) desde la tabla
 * de medias, que se actualiza al guardar cada Partida: nunca se agrega sobre toda la base. La
 * consumen KAN-30 y la API futura. No influye en la Nota.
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
                .filter(p -> p.clasificable() && p.rol() != null && !p.valores().isEmpty())
                .map(p -> Clasificador.clasificar(p.valores(), repositorio.medias(p.campeonId(), p.rol())))
                .orElse(RasgosDeEstilo.NINGUNO);
    }
}
