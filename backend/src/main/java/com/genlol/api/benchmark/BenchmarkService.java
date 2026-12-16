package com.genlol.api.benchmark;

import com.genlol.api.evaluacion.Metrica;
import com.genlol.api.modelo.Rol;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Benchmarks de las 7 Métricas de la Nota por tier y Rol (KAN-81). Se acumulan al guardar cada Partida
 * (suma y cantidad, nunca se agrega sobre toda la base) y se consultan con respaldo al promedio global
 * del Rol cuando el tier tiene pocas muestras. Sin endpoint público: lo consume, a futuro, el detalle
 * de Partida.
 */
@Service
public class BenchmarkService {

    /** Muestras mínimas de un tier y Rol para usar su promedio; con menos, el del Rol. */
    public static final int MUESTRAS_MINIMAS = 10;

    private final BenchmarkRepositorio repositorio;

    BenchmarkService(BenchmarkRepositorio repositorio) {
        this.repositorio = repositorio;
    }

    /**
     * Suma una Partida a los benchmarks. Se une a la transacción de quien la guarda: si esa falla, no
     * cambia nada. Idempotente por Partida ({@code benchmark_partida}): reimportar o correr el backfill
     * no cuenta dos veces. Las Partidas no elegibles (cola no evaluable, Remake) quedan marcadas sin sumar.
     *
     * @return verdadero si la Partida se procesó ahora; falso si ya estaba acumulada o no existe
     */
    @Transactional
    public boolean acumular(long partidaId) {
        Optional<BenchmarkRepositorio.Partida> partida = repositorio.partida(partidaId);
        if (partida.isEmpty() || !repositorio.marcar(partidaId)) {
            return false;
        }
        BenchmarkRepositorio.Partida p = partida.get();
        Map<Long, Tier> tiers = new HashMap<>();
        if (p.datos().colaEvaluable() && !p.datos().remake()) {
            Map<Long, List<TierDelParticipante.Registro>> rangos =
                    repositorio.rangos(p.perfilPorParticipante().values().stream().distinct().sorted().toList(), p.colaId());
            p.perfilPorParticipante().forEach((participante, perfil) ->
                    TierDelParticipante.de(rangos.getOrDefault(perfil, List.of()), p.inicio())
                            .ifPresent(t -> tiers.put(participante, t)));
        }
        repositorio.sumar(SumasDePartida.de(p.datos(), tiers));
        return true;
    }

    /**
     * Promedio de una Métrica para un Rol. Con tier y al menos {@link #MUESTRAS_MINIMAS} muestras de ese
     * tier y Rol, el del tier; si no, el promedio global del Rol ({@code respaldo = true}). Vacío si no
     * hay datos del Rol.
     *
     * @param tier null si no se conoce el tier
     */
    @Transactional(readOnly = true)
    public Optional<Benchmark> consultar(Tier tier, Rol rol, Metrica metrica) {
        Objects.requireNonNull(rol);
        Objects.requireNonNull(metrica);
        if (tier != null) {
            Optional<Benchmark> deTier = repositorio.deTier(tier, rol, metrica).filter(b -> b.muestras() >= MUESTRAS_MINIMAS);
            if (deTier.isPresent()) {
                return deTier;
            }
        }
        return repositorio.deRol(rol, metrica);
    }

    /** Partidas sin acumular todavía (para el backfill). */
    public long contarPendientes() {
        return repositorio.contarPendientes();
    }

    /** Siguiente tanda de ids sin acumular, en orden de id. */
    public List<Long> pendientes(long despuesDe, int limite) {
        return repositorio.pendientes(despuesDe, limite);
    }
}
