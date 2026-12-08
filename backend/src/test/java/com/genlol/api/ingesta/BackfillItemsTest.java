package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.genlol.api.riot.Dormidor;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.transaction.support.TransactionOperations;

/** Backfill de ítems (KAN-60) sin base ni red: tandas, presupuesto, simulación y argumentos del comando. */
class BackfillItemsTest {

    private final BackfillItemsRepositorio repositorio = mock(BackfillItemsRepositorio.class);
    private final RiotClient riot = mock(RiotClient.class);
    private final List<Duration> pausas = new ArrayList<>();
    private final Dormidor dormidor = pausas::add;

    private BackfillItemsService servicio(int presupuesto, int lote) {
        when(repositorio.bloquear()).thenReturn(Optional.of(mock(BackfillItemsRepositorio.Bloqueo.class)));
        return new BackfillItemsService(repositorio, riot, TransactionOperations.withoutTransaction(),
                new BackfillItemsProperties(presupuesto, lote), dormidor);
    }

    private static BackfillItemsRepositorio.Pendiente pendiente(long id) {
        return new BackfillItemsRepositorio.Pendiente(id, "LA2_" + id, "la2");
    }

    private void riotDevuelve(long id) {
        when(repositorio.completar(eq(id), any())).thenReturn(10);
        String riotId = "LA2_" + id;
        when(riot.partida(eq(riotId), eq(Plataforma.LA2))).thenReturn(PartidasDePrueba.leer(
                PartidasDePrueba.jsonCompleto(riotId, "puuid-" + id, null, null)));
    }

    @Test
    void sinPendientesNoLlamaARiot() {
        when(repositorio.contarPendientes()).thenReturn(0L);

        BackfillItemsService.Resultado r = servicio(30, 50).correr(new BackfillItemsService.Opciones(false, null)).orElseThrow();

        assertThat(r.completadas()).isZero();
        verify(repositorio, never()).pendientes(anyLong(), anyInt());
        verify(riot, never()).partida(any(), any());
    }

    @Test
    void laSimulacionNoLeeTandasNiEscribeNiLlamaARiot() {
        when(repositorio.contarPendientes()).thenReturn(7L);

        BackfillItemsService.Resultado r = servicio(30, 50).correr(new BackfillItemsService.Opciones(true, null)).orElseThrow();

        assertThat(r.pendientes()).isEqualTo(7);
        assertThat(r.restantes()).isEqualTo(7);
        verify(repositorio, never()).pendientes(anyLong(), anyInt());
        verify(repositorio, never()).completar(anyLong(), any());
        verify(repositorio, never()).marcarRevisada(anyLong());
        verify(riot, never()).partida(any(), any());
    }

    @Test
    void respetaElMaximoYLeeEnTandasConKeyset() {
        when(repositorio.contarPendientes()).thenReturn(5L, 2L);
        when(repositorio.pendientes(0, 2)).thenReturn(List.of(pendiente(1), pendiente(2)));
        when(repositorio.pendientes(2, 1)).thenReturn(List.of(pendiente(3)));
        List.of(1L, 2L, 3L).forEach(this::riotDevuelve);

        BackfillItemsService.Resultado r = servicio(30, 2).correr(new BackfillItemsService.Opciones(false, 3)).orElseThrow();

        assertThat(r.completadas()).isEqualTo(3);
        verify(repositorio, times(3)).completar(anyLong(), any());
        verify(repositorio, never()).pendientes(eq(3L), anyInt());
    }

    @Test
    void esperaElPresupuestoPorMinutoEntreUnPedidoYOtro() {
        when(repositorio.contarPendientes()).thenReturn(3L, 0L);
        when(repositorio.pendientes(0, 50)).thenReturn(List.of(pendiente(1), pendiente(2), pendiente(3)));
        when(repositorio.pendientes(3, 50)).thenReturn(List.of());
        List.of(1L, 2L, 3L).forEach(this::riotDevuelve);

        servicio(30, 50).correr(new BackfillItemsService.Opciones(false, null));

        // 30 por minuto = uno cada 2 s; antes del primero no se espera.
        assertThat(pausas).containsExactly(Duration.ofSeconds(2), Duration.ofSeconds(2));
    }

    @Test
    void un404SeMarcaComoRevisadaYSigue() {
        when(repositorio.contarPendientes()).thenReturn(2L, 0L);
        when(repositorio.pendientes(0, 50)).thenReturn(List.of(pendiente(1), pendiente(2)));
        when(repositorio.pendientes(2, 50)).thenReturn(List.of());
        when(riot.partida(eq("LA2_1"), any())).thenThrow(new RiotException.NoEncontrado());
        riotDevuelve(2);

        BackfillItemsService.Resultado r = servicio(1000, 50).correr(new BackfillItemsService.Opciones(false, null)).orElseThrow();

        assertThat(r.omitidas()).isEqualTo(1);
        assertThat(r.completadas()).isEqualTo(1);
        verify(repositorio).marcarRevisada(1);
    }

    @Test
    void conElCircuitoAbiertoOLaKeyRechazadaSeDetieneSinMarcar() {
        when(repositorio.contarPendientes()).thenReturn(2L);
        when(repositorio.pendientes(0, 50)).thenReturn(List.of(pendiente(1), pendiente(2)));
        when(riot.partida(eq("LA2_1"), any())).thenThrow(new RiotException.NoDisponible("circuito abierto", null));

        BackfillItemsService.Resultado r = servicio(1000, 50).correr(new BackfillItemsService.Opciones(false, null)).orElseThrow();

        assertThat(r.detenido()).isTrue();
        verify(riot, never()).partida(eq("LA2_2"), any());
        verify(repositorio, never()).marcarRevisada(anyLong());
    }

    @Test
    void siNingunParticipanteCoincideNoSeCuentaComoCompletadaNiSeMarca() {
        when(repositorio.contarPendientes()).thenReturn(1L, 1L);
        when(repositorio.pendientes(0, 50)).thenReturn(List.of(pendiente(1)));
        when(repositorio.pendientes(1, 50)).thenReturn(List.of());
        riotDevuelve(1);
        when(repositorio.completar(eq(1L), any())).thenReturn(0);

        BackfillItemsService.Resultado r = servicio(1000, 50).correr(new BackfillItemsService.Opciones(false, null)).orElseThrow();

        assertThat(r.completadas()).isZero();
        assertThat(r.errores()).isEqualTo(1);
        verify(repositorio, never()).marcarRevisada(anyLong());
    }

    @Test
    void otraCorridaEnCursoNoArranca() {
        BackfillItemsService s = servicio(30, 50);
        when(repositorio.bloquear()).thenReturn(Optional.empty());

        assertThat(s.correr(new BackfillItemsService.Opciones(false, null))).isEmpty();
        verify(repositorio, never()).contarPendientes();
    }

    // --- argumentos del comando ---------------------------------------------

    private static final Instant AHORA = Instant.parse("2026-12-07T23:00:00Z");

    private static BackfillItemsService.Opciones opciones(String... args) {
        return BackfillItemsComando.opciones(new DefaultApplicationArguments(args), "db.ejemplo", AHORA);
    }

    private static Path backup(Path carpeta, Instant modificada, String contenido) throws IOException {
        Path archivo = carpeta.resolve("genlol.dump");
        Files.writeString(archivo, contenido);
        Files.setLastModifiedTime(archivo, FileTime.from(modificada));
        return archivo;
    }

    @Test
    void laSimulacionNoPideBackupNiConfirmacion() {
        assertThat(opciones("--dry-run")).isEqualTo(new BackfillItemsService.Opciones(true, null));
        assertThat(opciones("--dry-run", "--max=5")).isEqualTo(new BackfillItemsService.Opciones(true, 5));
    }

    @Test
    void sinBackupOSinConfirmarElHostNoCorre(@TempDir Path carpeta) throws IOException {
        Path ok = backup(carpeta, AHORA.minus(Duration.ofHours(1)), "copia");
        assertThatThrownBy(() -> opciones("--confirmar=db.ejemplo")).hasMessageContaining("--backup");
        assertThatThrownBy(() -> opciones("--backup=" + ok)).hasMessageContaining("--confirmar");
        assertThatThrownBy(() -> opciones("--backup=" + ok, "--confirmar=otra.base")).hasMessageContaining("no coincide");
        assertThatThrownBy(() -> opciones("--backup=" + carpeta.resolve("no-existe.dump"), "--confirmar=db.ejemplo"))
                .hasMessageContaining("no existe");
        assertThat(opciones("--backup=" + ok, "--confirmar=db.ejemplo", "--max=10"))
                .isEqualTo(new BackfillItemsService.Opciones(false, 10));
    }

    @Test
    void unBackupVacioOViejoNoSirve(@TempDir Path carpeta) throws IOException {
        Path vacio = backup(carpeta, AHORA, "");
        assertThatThrownBy(() -> opciones("--backup=" + vacio, "--confirmar=db.ejemplo")).hasMessageContaining("vacía");
        Path viejo = backup(carpeta, AHORA.minus(Duration.ofHours(25)), "copia");
        assertThatThrownBy(() -> opciones("--backup=" + viejo, "--confirmar=db.ejemplo")).hasMessageContaining("24 h");
    }

    @Test
    void elMaximoVaEntreUnoYCienMil() {
        for (String max : List.of("0", "-1", "100001", "abc", "")) {
            assertThatThrownBy(() -> opciones("--dry-run", "--max=" + max)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> opciones("--dry-run", "--max=1", "--max=2")).hasMessageContaining("una sola vez");
    }

    @Test
    void elHostSaleDeLaUrlJdbc() {
        assertThat(BackfillItemsComando.hostDe("jdbc:postgresql://ep-x.neon.tech:5432/neondb?sslmode=require"))
                .isEqualTo("ep-x.neon.tech");
        assertThatThrownBy(() -> BackfillItemsComando.hostDe("jdbc:postgresql:///solo-base"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void elSqlDelBackfillNoBorraNada() throws IOException {
        String fuente = Files.readString(Path.of("src/main/java/com/genlol/api/ingesta/BackfillItemsRepositorio.java"))
                + Files.readString(Path.of("src/main/resources/db/migration/V15__backfill_items.sql"));
        assertThat(fuente.toUpperCase()).doesNotContain("DELETE").doesNotContain("TRUNCATE").doesNotContain("DROP");
    }
}
