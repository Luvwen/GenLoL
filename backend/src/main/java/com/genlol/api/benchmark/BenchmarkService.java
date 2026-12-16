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
        Optional<Benchmark> deTier = tier == null ? Optional.empty() : repositorio.deTier(tier, rol, metrica);
        return elegir(deTier, deTier.isPresent() && deTier.get().muestras() >= MUESTRAS_MINIMAS
                ? Optional.empty() : repositorio.deRol(rol, metrica));
    }

    /**
     * Regla pura compartida: el promedio del tier si tiene al menos {@link #MUESTRAS_MINIMAS} muestras; si
     * no, el global del Rol (con {@code respaldo = true}).
     */
    static Optional<Benchmark> elegir(Optional<Benchmark> deTier, Optional<Benchmark> deRol) {
        Optional<Benchmark> suficiente = deTier.filter(b -> b.muestras() >= MUESTRAS_MINIMAS);
        return suficiente.isPresent() ? suficiente : deRol;
    }

    /**
     * Benchmarks de cada Participante de una Partida, por id de Participante, para el detalle. Calcula el
     * tier con la misma regla que {@link #acumular} (solo en colas evaluables y sin Remake; si no, sin tier y
     * con el promedio del Rol) y aplica {@link #elegir} en memoria sobre dos lecturas en lote. Los
     * Participantes sin Rol conocido no aparecen en el mapa; una Métrica sin datos del Rol falta en su
     * {@code porMetrica}. Vacío si la Partida no existe.
     */
    @Transactional(readOnly = true)
    public Map<Long, BenchmarksDeParticipante> dePartida(long partidaId) {
        Optional<BenchmarkRepositorio.Partida> partida = repositorio.partida(partidaId);
        if (partida.isEmpty()) {
            return Map.of();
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
        Map<BenchmarkRepositorio.ClaveTierRol, Benchmark> porTier = repositorio.todosDeTier();
        Map<BenchmarkRepositorio.ClaveRolMetrica, Benchmark> porRol = repositorio.todosDeRol();
        Map<Long, BenchmarksDeParticipante> resultado = new HashMap<>();
        for (var participante : p.datos().participantes()) {
            Rol rol = rolDe(participante.rol());
            if (rol == null) {
                continue;
            }
            Tier tier = tiers.get(participante.id());
            Map<Metrica, Benchmark> metricas = new java.util.EnumMap<>(Metrica.class);
            for (Metrica m : Metrica.values()) {
                Optional<Benchmark> deTier = tier == null ? Optional.empty()
                        : Optional.ofNullable(porTier.get(new BenchmarkRepositorio.ClaveTierRol(tier, rol, m)));
                elegir(deTier, Optional.ofNullable(porRol.get(new BenchmarkRepositorio.ClaveRolMetrica(rol, m))))
                        .ifPresent(b -> metricas.put(m, b));
            }
            resultado.put(participante.id(), new BenchmarksDeParticipante(tier, Map.copyOf(metricas)));
        }
        return resultado;
    }

    private static Rol rolDe(String codigo) {
        for (Rol r : Rol.values()) {
            if (r.name().equals(codigo)) {
                return r;
            }
        }
        return null;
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
