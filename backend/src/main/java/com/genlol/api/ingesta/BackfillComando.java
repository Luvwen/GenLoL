package com.genlol.api.ingesta;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Comando manual de los backfills de Partidas: {@code items} (ítems, runas y hechizos, KAN-60) y
 * {@code build} (runas completas, orden de compra y habilidades, KAN-69) y
 * {@code benchmark} (benchmarks por tier y Rol, KAN-81, sin llamadas a Riot). Existe solo con el perfil de Spring {@code backfill} (apagado por defecto) y no abre ninguna ruta HTTP:
 * {@code application-backfill.yml} arranca la app sin servidor web.
 *
 * <pre>
 * --comando=items|build|benchmark  qué backfill corre (obligatorio: no hay uno por defecto)
 * --dry-run              solo cuenta las Partidas pendientes: no escribe ni llama a Riot
 * --max=N                procesa como mucho N Partidas
 * --backup=RUTA          copia de seguridad de scripts/backup-db.sh (obligatoria para escribir)
 * --confirmar=HOST       host de la base, para no correrlo contra otra (obligatorio para escribir)
 * </pre>
 *
 * Sin los argumentos obligatorios termina con error antes de tocar la base.
 */
@Component
@Profile("backfill")
class BackfillComando implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BackfillComando.class);

    /** Una copia más vieja no protege lo de hoy. */
    static final Duration ANTIGUEDAD_MAXIMA_BACKUP = Duration.ofHours(24);
    static final int MAXIMO_PERMITIDO = 100_000;

    /** Los backfills disponibles; el nombre es el valor de --comando. */
    enum Comando {
        ITEMS, BUILD, BENCHMARK
    }

    private final BackfillItemsService items;
    private final BackfillBuildService build;
    private final BackfillBenchmarkService benchmark;
    private final DataSource dataSource;

    BackfillComando(BackfillItemsService items, BackfillBuildService build, BackfillBenchmarkService benchmark,
            DataSource dataSource) {
        this.items = items;
        this.build = build;
        this.benchmark = benchmark;
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) {
        Comando comando = comando(args);
        // El host de la conexión real (no de la configuración): es la base que se va a tocar.
        String host;
        try (Connection conexion = dataSource.getConnection()) {
            host = hostDe(conexion.getMetaData().getURL());
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo conectar a la base", e);
        }
        BackfillItemsService.Opciones opciones = opciones(args, host, Instant.now());
        log.info("Backfill {} contra la base en {}{}", comando.name().toLowerCase(Locale.ROOT), host,
                opciones.maximo() == null ? "" : " (máximo " + opciones.maximo() + " Partidas)");
        Optional<BackfillItemsService.Resultado> resultado = switch (comando) {
            case ITEMS -> items.correr(opciones);
            case BUILD -> build.correr(opciones);
            case BENCHMARK -> benchmark.correr(opciones);
        };
        BackfillItemsService.Resultado r = resultado
                .orElseThrow(() -> new IllegalStateException("Ya hay otra corrida del backfill en curso"));
        if (r.detenido()) {
            throw new IllegalStateException("El backfill se detuvo: Riot no está disponible. Se puede relanzar");
        }
    }

    static Comando comando(ApplicationArguments args) {
        return switch (unico(args, "comando").orElse("")) {
            case "items" -> Comando.ITEMS;
            case "build" -> Comando.BUILD;
            case "benchmark" -> Comando.BENCHMARK;
            default -> throw new IllegalArgumentException("Falta --comando=items, --comando=build o --comando=benchmark");
        };
    }

    /** Valida los argumentos. Cualquier problema corta el arranque, antes de tocar la base. */
    static BackfillItemsService.Opciones opciones(ApplicationArguments args, String hostBase, Instant ahora) {
        boolean simulacion = args.containsOption("dry-run");
        Integer maximo = maximo(unico(args, "max"));
        if (simulacion) {
            return new BackfillItemsService.Opciones(true, maximo);
        }
        Path backup = unico(args, "backup").map(Path::of)
                .orElseThrow(() -> new IllegalArgumentException("Falta --backup con la copia de scripts/backup-db.sh"));
        verificarBackup(backup, ahora);
        String confirmado = unico(args, "confirmar")
                .orElseThrow(() -> new IllegalArgumentException("Falta --confirmar con el host de la base (" + hostBase + ")"));
        if (!confirmado.equals(hostBase)) {
            throw new IllegalArgumentException("--confirmar no coincide con el host de la base (" + hostBase + ")");
        }
        return new BackfillItemsService.Opciones(false, maximo);
    }

    static void verificarBackup(Path backup, Instant ahora) {
        try {
            if (!Files.isRegularFile(backup) || Files.size(backup) == 0) {
                throw new IllegalArgumentException("La copia de seguridad no existe o está vacía");
            }
            Instant modificada = Files.getLastModifiedTime(backup).toInstant();
            if (modificada.isBefore(ahora.minus(ANTIGUEDAD_MAXIMA_BACKUP))) {
                throw new IllegalArgumentException("La copia de seguridad tiene más de 24 h: correr scripts/backup-db.sh");
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer la copia de seguridad", e);
        }
    }

    private static Integer maximo(Optional<String> valor) {
        if (valor.isEmpty()) {
            return null;
        }
        try {
            int n = Integer.parseInt(valor.get());
            if (n >= 1 && n <= MAXIMO_PERMITIDO) {
                return n;
            }
        } catch (NumberFormatException e) {
            // cae al error de abajo
        }
        throw new IllegalArgumentException("--max debe ser un entero entre 1 y " + MAXIMO_PERMITIDO);
    }

    private static Optional<String> unico(ApplicationArguments args, String nombre) {
        List<String> valores = args.getOptionValues(nombre);
        if (valores == null || valores.isEmpty()) {
            return Optional.empty();
        }
        if (valores.size() > 1 || valores.get(0).isBlank()) {
            throw new IllegalArgumentException("--" + nombre + " va una sola vez y con valor");
        }
        return Optional.of(valores.get(0).strip());
    }

    /** Host de la URL JDBC (jdbc:postgresql://host:puerto/base?...): es lo que se pide confirmar. */
    static String hostDe(String urlJdbc) {
        String sinPrefijo = urlJdbc == null ? "" : urlJdbc.replaceFirst("^jdbc:", "");
        String host = URI.create(sinPrefijo).getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalStateException("No se pudo leer el host de la base");
        }
        return host;
    }
}
