package com.genlol.api.campeones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.genlol.api.benchmark.Tier;
import com.genlol.api.modelo.Rol;
import com.genlol.api.riot.Plataforma;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

/** La caché de las estadísticas, con el repositorio falso y un reloj que avanza a mano. */
class EstadisticasServiceTest {

    private static final class Reloj extends Clock {
        private Instant ahora = Instant.parse("2026-12-23T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }

    private static final Map<Rol, Conteo> CON_PARTIDAS = Map.of(Rol.TOP, new Conteo(2, 1));

    private static final Supplier<Optional<CatalogoItems>> CATALOGO = () -> Optional.of(new CatalogoItems(Set.of(), Recetas.NINGUNA));

    private final Reloj reloj = new Reloj();
    private final CampeonesRepositorio repositorio = mock(CampeonesRepositorio.class);

    @BeforeEach
    void ejecutarLasConsultasDentroDeLaFoto() {
        when(repositorio.enLaMismaFoto(any())).thenAnswer(i -> i.<Supplier<?>>getArgument(0).get());
        when(repositorio.universo(any(), any())).thenReturn(Universo.sinTier(8, Map.of(1, Map.of(Rol.TOP, new Conteo(2, 1))), 4,
                Map.of(99, 1)));
    }

    @Test
    void elUniversoSeCalculaUnaVezPorTierYRegionSinImportarElCampeonNiQueNoTengaPartidas() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(Map.of());
        when(repositorio.porRol(1, null, null)).thenReturn(CON_PARTIDAS);
        var servicio = servicio(1);

        assertThat(servicio.estadisticas(campeon(1)).presencia().pickRate()).isEqualByComparingTo("25");
        for (int inventado = 90; inventado < 100; inventado++) {
            assertThat(servicio.estadisticas(campeon(inventado)).presencia().pickRate()).isZero();
        }
        assertThat(servicio.estadisticas(campeon(99)).presencia().banRate()).isEqualByComparingTo("25");
        servicio.estadisticas(new Filtros(1, Rol.JUNGLE, null, null));
        verify(repositorio, times(1)).universo(null, null);

        servicio.estadisticas(new Filtros(1, null, Tier.GOLD, null));
        servicio.estadisticas(new Filtros(1, null, null, Plataforma.LA2));
        servicio.estadisticas(campeon(1));
        verify(repositorio, times(3)).universo(any(), any());

        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(10));
        servicio.estadisticas(campeon(1));
        verify(repositorio, times(2)).universo(null, null);
    }

    private EstadisticasService servicio(int maximo) {
        return new EstadisticasService(repositorio, new CacheCampeonesProperties(maximo, Duration.ofMinutes(10)), CATALOGO,
                reloj);
    }

    private static Filtros campeon(int id) {
        return new Filtros(id, null, null, null);
    }

    private void verificarConsultas(int campeonId, int veces) {
        verify(repositorio, times(veces)).porRol(campeonId, null, null);
    }

    @Test
    void losPedidosSimultaneosDeCampeonesDistintosCompartenUnSoloAgregado() throws Exception {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        var seguir = new CountDownLatch(1);
        doAnswer(i -> {
            assertThat(seguir.await(10, TimeUnit.SECONDS)).isTrue();
            return Universo.sinTier(8, Map.of(), 0, Map.of());
        }).when(repositorio).universo(any(), any());
        var servicio = servicio(10);
        var respuestas = new ConcurrentLinkedQueue<Estadisticas>();

        List<Thread> hilos = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            int id = i;
            hilos.add(Thread.ofPlatform().start(() -> respuestas.add(servicio.estadisticas(campeon(id)))));
        }
        // Uno espera el latch dentro del agregado y los otros cuatro, su resultado.
        Instant limite = Instant.now().plusSeconds(10);
        while (hilos.stream().anyMatch(h -> h.getState() != Thread.State.WAITING
                && h.getState() != Thread.State.TIMED_WAITING)) {
            assertThat(Instant.now()).isBefore(limite);
            Thread.sleep(5);
        }
        seguir.countDown();
        for (Thread hilo : hilos) {
            hilo.join(Duration.ofSeconds(10));
        }

        assertThat(respuestas).hasSize(5).allSatisfy(r -> assertThat(r.presencia().basePickRate()).isEqualTo(8));
        verify(repositorio, times(1)).universo(any(), any());
    }

    @Test
    void siFallaElAgregadoLaRespuestaSaleIgualSinPresenciaNiCategoriaYSeReintenta() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        doThrow(new QueryTimeoutException("tarde")).when(repositorio).universo(any(), any());
        var servicio = servicio(10);

        var sinAgregado = servicio.estadisticas(campeon(1));
        assertThat(sinAgregado.partidas()).isEqualTo(2);
        assertThat(sinAgregado.presencia()).isEqualTo(Presencia.NO_DISPONIBLE);
        assertThat(sinAgregado.categoria()).isEqualTo(Categoria.NO_DISPONIBLE);

        doReturn(Universo.conTier(10, Map.of())).when(repositorio).universo(any(), any());
        assertThat(servicio.estadisticas(campeon(1)).presencia().basePickRate()).isEqualTo(10);
        verificarConsultas(1, 1);
    }

    @Test
    void unErrorDeProgramacionEnElAgregadoNoSeDisimula() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        doThrow(new IllegalStateException("error propio")).when(repositorio).universo(any(), any());

        assertThatThrownBy(() -> servicio(10).estadisticas(campeon(1))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sinCatalogoLaRespuestaNoSeGuardaYElCatalogoSeResuelveAntesDeLaTransaccion() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        List<String> orden = new ArrayList<>();
        doAnswer(i -> {
            orden.add("foto");
            return i.<Supplier<?>>getArgument(0).get();
        }).when(repositorio).enLaMismaFoto(any());
        var disponible = new AtomicReference<Optional<CatalogoItems>>(Optional.empty());
        var servicio = new EstadisticasService(repositorio,
                new CacheCampeonesProperties(10, Duration.ofMinutes(10)), () -> {
                    orden.add("catálogo");
                    return disponible.get();
                }, reloj);

        assertThat(servicio.estadisticas(campeon(1)).items().completosDisponibles()).isFalse();
        disponible.set(CATALOGO.get());
        assertThat(servicio.estadisticas(campeon(1)).items().completosDisponibles()).isTrue();
        servicio.estadisticas(campeon(1));      // ya en la caché: ni catálogo ni base

        assertThat(orden).containsExactly("catálogo", "foto", "catálogo", "foto");
        verificarConsultas(1, 2);
    }

    @Test
    void lasFilasSeLeenUnaVezDelRolAplicadoYSoloSiTienePartidas() {
        when(repositorio.porRol(anyInt(), any(), any()))
                .thenReturn(Map.of(Rol.TOP, new Conteo(1, 0), Rol.MIDDLE, new Conteo(2, 1)));
        when(repositorio.porRol(99, null, null)).thenReturn(Map.of());
        doAnswer(i -> {
            i.<Consumer<FilaCampeon>>getArgument(4)
                    .accept(new FilaCampeon(true, 14, 4, null, null, null, null, null, null, null));
            return null;
        }).when(repositorio).filas(anyInt(), any(), any(), any(), any());
        var servicio = servicio(10);

        var sinPartidas = servicio.estadisticas(campeon(99));
        var rolSinPartidas = servicio.estadisticas(new Filtros(1, Rol.JUNGLE, null, null));
        verify(repositorio, never()).filas(anyInt(), any(), any(), any(), any());
        for (var vacia : List.of(sinPartidas, rolSinPartidas)) {
            assertThat(vacia.hechizos().partidasConDato()).isZero();
            assertThat(vacia.runas().principales()).isNull();
            assertThat(vacia.habilidades().prioridad()).isNull();
        }

        var masJugado = servicio.estadisticas(campeon(1));
        servicio.estadisticas(campeon(1));      // en caché: no vuelve a leer
        verify(repositorio, times(1)).filas(eq(1), eq(Rol.MIDDLE), isNull(), isNull(), any());
        assertThat(masJugado.hechizos().hechizo1()).isEqualTo(4);
        assertThat(masJugado.hechizos().partidasConDato()).isEqualTo(1);
    }

    @Test
    void dentroDelTtlNoVuelveAConsultarYVencidaSi() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        var servicio = servicio(10);

        servicio.estadisticas(campeon(1));
        reloj.ahora = reloj.ahora.plus(Duration.ofMinutes(10)).minusMillis(1);
        servicio.estadisticas(campeon(1));
        verificarConsultas(1, 1);

        reloj.ahora = reloj.ahora.plusMillis(1);
        servicio.estadisticas(campeon(1));
        verificarConsultas(1, 2);
    }

    @Test
    void alSuperarElTopeSaleLaMenosUsadaYLosResultadosSinPartidasNoOcupanLugar() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        when(repositorio.porRol(99, null, null)).thenReturn(Map.of());
        var servicio = servicio(2);

        servicio.estadisticas(campeon(1));
        servicio.estadisticas(campeon(2));
        servicio.estadisticas(campeon(1));    // la 2 queda como la menos usada
        servicio.estadisticas(campeon(99));   // sin Partidas: no se guarda ni desplaza
        servicio.estadisticas(campeon(99));
        servicio.estadisticas(campeon(2));
        verificarConsultas(2, 1);
        verificarConsultas(99, 2);

        servicio.estadisticas(campeon(1));    // ahora la menos usada es la 1
        servicio.estadisticas(campeon(3));    // desplaza a la 2
        servicio.estadisticas(campeon(1));
        servicio.estadisticas(campeon(2));
        verificarConsultas(1, 1);
        verificarConsultas(2, 2);
    }

    @Test
    void laClaveSonLosFiltrosNormalizados() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        var servicio = servicio(10);

        // La lista de la entrada guardada: la respuesta se arma en cada pedido, con la Presencia.
        var primero = servicio.estadisticas(Filtros.de("5", "top", "gold", "LA2")).posiciones();
        assertThat(servicio.estadisticas(Filtros.de("5", "TOP", "GOLD", "la2")).posiciones()).isSameAs(primero);
        assertThat(servicio.estadisticas(Filtros.de("5", "", null, "")).posiciones())
                .isSameAs(servicio.estadisticas(Filtros.de("5", null, "", null)).posiciones());
        for (Filtros distinto : List.of(Filtros.de("6", "top", "gold", "la2"), Filtros.de("5", "jungle", "gold", "la2"),
                Filtros.de("5", "top", "iron", "la2"), Filtros.de("5", "top", "gold", "la1"))) {
            assertThat(servicio.estadisticas(distinto).posiciones()).isNotSameAs(primero);
        }
        verify(repositorio, times(6)).porRol(anyInt(), any(), any());
    }

    @Test
    void losPedidosSimultaneosHacenUnSoloCalculoYUnErrorLlegaATodosSinQuedarGuardado() throws Exception {
        var falla = new IllegalStateException("base caída");
        var adentro = new CountDownLatch(1);
        var seguir = new CountDownLatch(1);
        when(repositorio.porRol(anyInt(), any(), any())).thenAnswer(i -> {
            adentro.countDown();
            assertThat(seguir.await(10, TimeUnit.SECONDS)).isTrue();
            throw falla;
        });
        var servicio = servicio(10);
        var errores = new ConcurrentLinkedQueue<Throwable>();
        Runnable pedido = () -> {
            try {
                servicio.estadisticas(campeon(1));
            } catch (Throwable e) {
                errores.add(e);
            }
        };

        List<Thread> hilos = new ArrayList<>();
        hilos.add(Thread.ofPlatform().start(pedido));
        assertThat(adentro.await(10, TimeUnit.SECONDS)).isTrue();
        for (int i = 0; i < 4; i++) {
            hilos.add(Thread.ofPlatform().start(pedido));
        }
        Instant limite = Instant.now().plusSeconds(10);
        while (hilos.stream().skip(1).anyMatch(h -> h.getState() != Thread.State.WAITING)) {
            assertThat(Instant.now()).isBefore(limite);
            Thread.sleep(5);
        }
        seguir.countDown();
        for (Thread hilo : hilos) {
            hilo.join(Duration.ofSeconds(10));
        }

        assertThat(errores).hasSize(5).allSatisfy(e -> assertThat(e).isSameAs(falla));
        verificarConsultas(1, 1);
        assertThatThrownBy(() -> servicio.estadisticas(campeon(1))).isSameAs(falla);
        verificarConsultas(1, 2);
    }

    @Test
    void losPedidosSimultaneosConResultadoValidoRecibenLaMismaInstanciaConUnaSolaConsulta() throws Exception {
        var adentro = new CountDownLatch(1);
        var seguir = new CountDownLatch(1);
        when(repositorio.porRol(anyInt(), any(), any())).thenAnswer(i -> {
            adentro.countDown();
            assertThat(seguir.await(10, TimeUnit.SECONDS)).isTrue();
            return CON_PARTIDAS;
        });
        var servicio = servicio(10);
        var respuestas = new ConcurrentLinkedQueue<Estadisticas>();
        Runnable pedido = () -> respuestas.add(servicio.estadisticas(campeon(1)));

        List<Thread> hilos = new ArrayList<>();
        hilos.add(Thread.ofPlatform().start(pedido));
        assertThat(adentro.await(10, TimeUnit.SECONDS)).isTrue();
        for (int i = 0; i < 4; i++) {
            hilos.add(Thread.ofPlatform().start(pedido));
        }
        Instant limite = Instant.now().plusSeconds(10);
        while (hilos.stream().skip(1).anyMatch(h -> h.getState() != Thread.State.WAITING)) {
            assertThat(Instant.now()).isBefore(limite);
            Thread.sleep(5);
        }
        seguir.countDown();
        for (Thread hilo : hilos) {
            hilo.join(Duration.ofSeconds(10));
        }

        assertThat(respuestas).hasSize(5);
        Estadisticas primera = respuestas.peek();
        assertThat(respuestas).allSatisfy(r -> assertThat(r.posiciones()).isSameAs(primera.posiciones()));
        verificarConsultas(1, 1);
        verify(repositorio, times(1)).universo(any(), any());
    }

    @Test
    void disparaElCicloConYSinCacheConUnFrenoEnMemoriaYSinQueUnaFallaLlegueALaRespuesta() {
        when(repositorio.porRol(anyInt(), any(), any())).thenReturn(CON_PARTIDAS);
        List<Runnable> enCola = new ArrayList<>();
        var disparos = new java.util.concurrent.atomic.AtomicInteger();
        var servicio = new EstadisticasService(repositorio, new CacheCampeonesProperties(10, Duration.ofMinutes(10)),
                CATALOGO, reloj, disparos::incrementAndGet, enCola::add);

        servicio.estadisticas(campeon(1));
        servicio.estadisticas(campeon(2));      // dentro del freno: ni se intenta
        assertThat(enCola).hasSize(1);
        assertThat(disparos).hasValue(0);       // va a otro hilo

        reloj.ahora = reloj.ahora.plus(EstadisticasService.FRENO_DISPARO);
        servicio.estadisticas(campeon(1));      // con la respuesta en caché también dispara
        assertThat(enCola).hasSize(2);
        verificarConsultas(1, 1);
        enCola.forEach(Runnable::run);
        assertThat(disparos).hasValue(2);

        var roto = new EstadisticasService(repositorio, new CacheCampeonesProperties(10, Duration.ofMinutes(10)),
                CATALOGO, reloj, () -> { }, tarea -> {
                    throw new java.util.concurrent.RejectedExecutionException();
                });
        assertThat(roto.estadisticas(campeon(1)).partidas()).isEqualTo(2);
    }
}
