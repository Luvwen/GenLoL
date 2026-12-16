package com.genlol.api.apex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;

import com.genlol.api.riot.ColaApex;
import com.genlol.api.riot.CuentaRiot;
import com.genlol.api.riot.InvocadorRiot;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class ApexEnriquecimientoServiceTest {

    private static final Instant AHORA = Instant.parse("2026-12-16T12:00:00Z");
    private static final Duration TTL = Duration.ofDays(7);
    private static final Duration LEASE = Duration.ofMinutes(2);
    private static final Plataforma LA2 = Plataforma.LA2;

    private final RiotClient riot = mock(RiotClient.class);
    private final ApexRepositorio repositorio = mock(ApexRepositorio.class);
    private final Clock reloj = Clock.fixed(AHORA, ZoneOffset.UTC);
    private final List<Runnable> pendientes = new ArrayList<>();
    private final Executor manual = pendientes::add;

    private ApexEnriquecimientoService servicio(int tope) {
        return new ApexEnriquecimientoService(riot, repositorio, reloj, tope, TTL, LEASE, manual);
    }

    private void pendientes(String... puuids) {
        when(repositorio.pendientesDeEnriquecer(eq("la2"), eq(420), any(), eq(TTL), anyInt())).thenReturn(List.of(puuids));
    }

    private void cuentaOk(String puuid) {
        when(riot.cuentaPorPuuidSiHayCupo(puuid, LA2))
                .thenReturn(Optional.of(new CuentaRiot(puuid, "Nombre-" + puuid, "LAS")));
    }

    private void invocadorOk(String puuid, long icono) {
        when(riot.invocadorSiHayCupo(puuid, LA2)).thenReturn(Optional.of(new InvocadorRiot(icono, 400L)));
    }

    @Test
    void priorizaALosMejorPosicionadosEnElOrdenDelRepositorio() {
        pendientes("p1", "p2", "p3");
        for (String p : List.of("p1", "p2", "p3")) {
            cuentaOk(p);
            invocadorOk(p, 10);
        }

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        InOrder orden = inOrder(riot);
        orden.verify(riot).cuentaPorPuuidSiHayCupo("p1", LA2);
        orden.verify(riot).invocadorSiHayCupo("p1", LA2);
        orden.verify(riot).cuentaPorPuuidSiHayCupo("p2", LA2);
        orden.verify(riot).invocadorSiHayCupo("p2", LA2);
        orden.verify(riot).cuentaPorPuuidSiHayCupo("p3", LA2);
        verify(repositorio).guardarCuenta("p1", "Nombre-p1", "LAS");
        verify(repositorio).guardarIcono("p1", 10, AHORA);
    }

    @Test
    void sinCupoOConUn429CortaElCicloSinLlamarMasNiMarcarFallas() {
        pendientes("p1", "p2", "p3");
        cuentaOk("p1");
        invocadorOk("p1", 10);
        when(riot.cuentaPorPuuidSiHayCupo("p2", LA2)).thenReturn(Optional.empty());      // sin cupo

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        verify(riot, never()).cuentaPorPuuidSiHayCupo("p3", LA2);
        verify(repositorio, never()).registrarFalla(anyString(), any());
        // Siempre baja prioridad: nunca las variantes que esperan cupo.
        verify(riot, never()).invocador(anyString(), any());

        // Un 429 (NoDisponible) en summoner-v4 también corta, y la cuenta ya obtenida queda guardada.
        pendientes("q1", "q2");
        cuentaOk("q1");
        when(riot.invocadorSiHayCupo("q1", LA2)).thenThrow(new RiotException.NoDisponible("HTTP 429", null, true));

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        verify(riot, never()).cuentaPorPuuidSiHayCupo("q2", LA2);
        verify(repositorio).guardarCuenta("q1", "Nombre-q1", "LAS");
        verify(repositorio, never()).guardarIcono(eq("q1"), any(), any());
        verify(repositorio, never()).registrarFalla(anyString(), any());
    }

    @Test
    void sinDatoElJugadorViajaConRiotIdEIconoNulos() {
        var jugador = new JugadorApex("p1", null, null);

        assertThat(jugador.nombreJuego()).isNull();
        assertThat(jugador.etiqueta()).isNull();
        assertThat(jugador.iconoId()).isNull();

        // Un Riot ID inválido de Riot no se guarda: cuenta como falla del jugador, no pisa nada.
        pendientes("p1");
        when(riot.cuentaPorPuuidSiHayCupo("p1", LA2)).thenReturn(Optional.of(new CuentaRiot("p1", "  ", "LAS")));

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        verify(repositorio, never()).guardarCuenta(anyString(), any(), any());
        verify(repositorio).registrarFalla("p1", AHORA);
    }

    @Test
    void unaFallaDeAccountOSummonerNoRompeNiPisaDatosYSeReintenta() {
        pendientes("p1", "p2", "p3");
        when(riot.cuentaPorPuuidSiHayCupo("p1", LA2)).thenThrow(new RiotException.NoEncontrado());
        cuentaOk("p2");
        when(riot.invocadorSiHayCupo("p2", LA2)).thenThrow(new RiotException.NoEncontrado());
        cuentaOk("p3");
        invocadorOk("p3", 123_456);        // ícono fuera de rango: no se guarda, pero sí cierra la consulta

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        verify(repositorio).registrarFalla("p1", AHORA);                    // 404: backoff y sigue
        verify(repositorio, never()).guardarCuenta(eq("p1"), any(), any());
        verify(repositorio).guardarCuenta("p2", "Nombre-p2", "LAS");        // el Riot ID se conserva
        verify(repositorio).registrarFalla("p2", AHORA);
        verify(repositorio, never()).guardarIcono(eq("p2"), any(), any());
        verify(repositorio).guardarIcono("p3", null, AHORA);                // nunca pisa con un valor inválido
        verify(repositorio, never()).registrarFalla(eq("p3"), any());
    }

    @Test
    void respetaElTopePorCicloYElLeaseDeLaBase() {
        ApexEnriquecimientoService servicio = servicio(7);
        when(repositorio.tomarEnriquecimiento("la2", 420, AHORA, LEASE)).thenReturn(false);

        servicio.enriquecerSiCorresponde(LA2, ColaApex.SOLO);

        assertThat(pendientes).isEmpty();      // intervalo mínimo no cumplido: no lanza nada

        when(repositorio.tomarEnriquecimiento("la2", 420, AHORA, LEASE)).thenReturn(true);
        servicio.enriquecerSiCorresponde(LA2, ColaApex.SOLO);
        servicio.enriquecerSiCorresponde(LA2, ColaApex.FLEX);      // single-flight: mismo ciclo en curso de la región

        assertThat(pendientes).hasSize(1);
        verify(repositorio, times(2)).tomarEnriquecimiento(anyString(), anyInt(), any(), any());
        pendientes.forEach(Runnable::run);
        verify(repositorio).pendientesDeEnriquecer("la2", 420, AHORA, TTL, 7);       // el tope llega como límite
    }

    @Test
    void unDosXXSinCuerpoEsFallaDelJugadorYElCicloSigueConElSiguiente() {
        pendientes("p1", "p2");
        when(riot.cuentaPorPuuidSiHayCupo("p1", LA2)).thenThrow(new RiotException.RespuestaInvalida());
        cuentaOk("p2");
        invocadorOk("p2", 10);

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        verify(repositorio).registrarFalla("p1", AHORA);
        verify(repositorio).guardarIcono("p2", 10, AHORA);
    }

    @Test
    void un5xxRegistraFallaYCortaPeroUn429NoMarcaFalla() {
        pendientes("p1", "p2");
        when(riot.cuentaPorPuuidSiHayCupo("p1", LA2)).thenThrow(new RiotException.NoDisponible("HTTP 503", null));

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        verify(repositorio).registrarFalla("p1", AHORA);
        verify(riot, never()).cuentaPorPuuidSiHayCupo("p2", LA2);

        pendientes("q1", "q2");
        when(riot.cuentaPorPuuidSiHayCupo("q1", LA2)).thenThrow(new RiotException.NoDisponible("HTTP 429", null, true));

        servicio(10).ciclo(LA2, ColaApex.SOLO);

        verify(repositorio, never()).registrarFalla(eq("q1"), any());
        verify(riot, never()).cuentaPorPuuidSiHayCupo("q2", LA2);
    }
}
