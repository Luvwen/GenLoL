package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.sql.DataSource;

import com.genlol.api.riot.RiotClient;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.transaction.support.TransactionOperations;

/** Backfill de la build (KAN-69) sin base ni red: presupuesto y elección del comando. */
class BackfillBuildTest {

    @Test
    void cadaUnoDeLosDosPedidosPorPartidaEsperaElPresupuesto() {
        BackfillBuildRepositorio repositorio = mock(BackfillBuildRepositorio.class);
        BackfillItemsRepositorio bloqueos = mock(BackfillItemsRepositorio.class);
        RiotClient riot = mock(RiotClient.class);
        List<Duration> pausas = new ArrayList<>();
        when(bloqueos.bloquear()).thenReturn(Optional.of(mock(BackfillItemsRepositorio.Bloqueo.class)));
        when(repositorio.contarPendientes()).thenReturn(2L, 0L);
        when(repositorio.pendientes(0, 50)).thenReturn(List.of(
                new BackfillItemsRepositorio.Pendiente(1, "LA2_1", "la2"),
                new BackfillItemsRepositorio.Pendiente(2, "LA2_2", "la2")));
        when(repositorio.completar(anyLong(), any())).thenReturn(10);
        for (String id : List.of("LA2_1", "LA2_2")) {
            when(riot.partida(eq(id), any())).thenReturn(
                    PartidasDePrueba.leer(PartidasDePrueba.jsonCompleto(id, "yo", null, null)));
            when(riot.cronologia(eq(id), any())).thenReturn(PartidasDePrueba.leerCronologia(
                    PartidasDePrueba.cronologia(id, "yo", PartidasDePrueba.EVENTOS)));
        }

        var r = new BackfillBuildService(repositorio, bloqueos, riot, TransactionOperations.withoutTransaction(),
                new BackfillBuildProperties(30, 50), pausas::add).correr(new BackfillItemsService.Opciones(false, null));

        assertThat(r.orElseThrow().completadas()).isEqualTo(2);
        // Cuatro pedidos, uno cada 2 s: antes del primero no se espera.
        assertThat(pausas).containsExactly(Duration.ofSeconds(2), Duration.ofSeconds(2), Duration.ofSeconds(2));
    }

    @Test
    void sinElegirElComandoNoSeConectaNiCorreNada() {
        BackfillItemsService items = mock(BackfillItemsService.class);
        BackfillBuildService build = mock(BackfillBuildService.class);
        DataSource base = mock(DataSource.class);
        BackfillComando comando = new BackfillComando(items, build, mock(BackfillBenchmarkService.class), base);

        for (String[] args : new String[][] {{"--dry-run"}, {"--comando=otro", "--dry-run"},
                {"--comando=items", "--comando=build"}}) {
            assertThatThrownBy(() -> comando.run(new DefaultApplicationArguments(args)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--comando");
        }
        verifyNoInteractions(items, build, base);
    }

    @Test
    void cadaComandoCorreSoloSuBackfill() throws SQLException {
        for (String elegido : List.of("items", "build")) {
            BackfillItemsService items = mock(BackfillItemsService.class);
            BackfillBuildService build = mock(BackfillBuildService.class);
            DataSource base = mock(DataSource.class);
            Connection conexion = mock(Connection.class);
            DatabaseMetaData datos = mock(DatabaseMetaData.class);
            when(base.getConnection()).thenReturn(conexion);
            when(conexion.getMetaData()).thenReturn(datos);
            when(datos.getURL()).thenReturn("jdbc:postgresql://db.ejemplo/genlol");
            var resultado = Optional.of(new BackfillItemsService.Resultado(0, 0, 0, 0, 0, false));
            when(items.correr(any())).thenReturn(resultado);
            when(build.correr(any())).thenReturn(resultado);

            new BackfillComando(items, build, mock(BackfillBenchmarkService.class), base)
                    .run(new DefaultApplicationArguments("--comando=" + elegido, "--dry-run"));

            var simulacion = new BackfillItemsService.Opciones(true, null);
            if (elegido.equals("items")) {
                verify(items).correr(simulacion);
                verifyNoInteractions(build);
            } else {
                verify(build).correr(simulacion);
                verifyNoInteractions(items);
            }
        }
    }

    @Test
    void elSqlDelBackfillYLaMigracionNoBorranNada() throws IOException {
        String fuente = Files.readString(Path.of("src/main/java/com/genlol/api/ingesta/BackfillBuildRepositorio.java"))
                + Files.readString(Path.of("src/main/resources/db/migration/V17__build_de_participante.sql"))
                        .replace("ON DELETE CASCADE", "");
        assertThat(fuente.toUpperCase()).doesNotContain("DELETE").doesNotContain("TRUNCATE").doesNotContain("DROP");
    }
}
