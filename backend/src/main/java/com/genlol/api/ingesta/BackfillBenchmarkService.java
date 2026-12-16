package com.genlol.api.ingesta;

import com.genlol.api.benchmark.BenchmarkService;
import com.genlol.api.ingesta.RecorridoBackfill.Desenlace;
import com.genlol.api.riot.Dormidor;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Backfill de los benchmarks por tier y Rol (KAN-81): acumula las Partidas guardadas que todavía no
 * están en {@code benchmark_partida}. Lo lanza solo {@link BackfillComando} (perfil "backfill",
 * {@code --comando=benchmark}): no hay ruta HTTP. Una transacción por Partida, reanudable e idempotente
 * (el marcador de {@link BenchmarkService#acumular} impide contar dos veces, también las que ya sumó
 * la ingesta). No llama a Riot. Comparte el bloqueo con los otros backfills.
 */
@Service
public class BackfillBenchmarkService {

    private static final Logger log = LoggerFactory.getLogger(BackfillBenchmarkService.class);
    private static final String NOMBRE = "Backfill de benchmarks";

    private final BenchmarkService benchmarks;
    private final BackfillItemsRepositorio bloqueos;
    private final TransactionOperations tx;
    private final BackfillItemsProperties props;
    private final Dormidor dormidor;

    @Autowired
    BackfillBenchmarkService(BenchmarkService benchmarks, BackfillItemsRepositorio bloqueos, TransactionOperations tx,
            BackfillItemsProperties props) {
        this(benchmarks, bloqueos, tx, props, Dormidor.REAL);
    }

    BackfillBenchmarkService(BenchmarkService benchmarks, BackfillItemsRepositorio bloqueos, TransactionOperations tx,
            BackfillItemsProperties props, Dormidor dormidor) {
        this.benchmarks = benchmarks;
        this.bloqueos = bloqueos;
        this.tx = tx;
        this.props = props;
        this.dormidor = dormidor;
    }

    /** @return vacío si ya hay otra corrida en curso */
    public Optional<BackfillItemsService.Resultado> correr(BackfillItemsService.Opciones opciones) {
        Optional<BackfillItemsRepositorio.Bloqueo> bloqueo = bloqueos.bloquear();
        if (bloqueo.isEmpty()) {
            log.warn("{}: ya hay otra corrida en curso", NOMBRE);
            return Optional.empty();
        }
        try (BackfillItemsRepositorio.Bloqueo b = bloqueo.get()) {
            return Optional.of(new RecorridoBackfill(NOMBRE, benchmarks::contarPendientes, this::tanda, this::completar,
                    Duration.ZERO, props.lote(), 1, dormidor).recorrer(opciones));
        }
    }

    private List<BackfillItemsRepositorio.Pendiente> tanda(long despuesDe, int limite) {
        return benchmarks.pendientes(despuesDe, limite).stream()
                .map(id -> new BackfillItemsRepositorio.Pendiente(id, "", "")).toList();
    }

    private Desenlace completar(BackfillItemsRepositorio.Pendiente p) {
        try {
            return Boolean.TRUE.equals(tx.execute(s -> benchmarks.acumular(p.id()))) ? Desenlace.COMPLETADA : Desenlace.OMITIDA;
        } catch (RuntimeException e) {
            log.warn("{}: no se pudo acumular la Partida {}: {}", NOMBRE, p.id(), e.getClass().getSimpleName());
            return Desenlace.ERROR;
        }
    }
}
