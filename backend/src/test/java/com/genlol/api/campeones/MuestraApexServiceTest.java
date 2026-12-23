package com.genlol.api.campeones;

import static com.genlol.api.campeones.PartidasDeMuestra.cronologia;
import static com.genlol.api.campeones.PartidasDeMuestra.descargada;
import static com.genlol.api.campeones.PartidasDeMuestra.detalle;
import static com.genlol.api.campeones.PartidasDeMuestra.leerCronologia;
import static com.genlol.api.campeones.PartidasDeMuestra.puuid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.genlol.api.apex.ReceptorDePartidas.Descargada;
import com.genlol.api.ingesta.PartidaParaMuestra;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotClient;
import com.genlol.api.riot.RiotException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.util.unit.DataSize;

/** La captura de la Muestra Apex (KAN-111) con Riot y la base falsos. */
@ExtendWith(OutputCaptureExtension.class)
class MuestraApexServiceTest {

    private static final Plataforma LA2 = Plataforma.LA2;

    private final RiotClient riot = mock(RiotClient.class);
    private final MuestraRepositorio repositorio = mock(MuestraRepositorio.class);

    private MuestraApexService servicio(boolean habilitado) {
        return new MuestraApexService(repositorio, riot,
                new MuestraProperties(habilitado, 100, DataSize.ofMegabytes(350)));
    }

    @BeforeEach
    void conLugarYSinCupo() {
        when(repositorio.hayLugar(anyInt(), anyLong())).thenReturn(true);
        when(repositorio.guardar(anyString(), anyString(), any(), any(), any(), any(), anyInt()))
                .thenReturn(MuestraRepositorio.Guardado.GUARDADA);
        when(riot.cronologiaSiHayCupo(anyString(), any())).thenReturn(Optional.empty());
    }

    private void conCronologia(String id) {
        when(riot.cronologiaSiHayCupo(id, LA2)).thenReturn(Optional.of(leerCronologia(cronologia(id))));
    }

    @SuppressWarnings("unchecked")
    private List<MuestraRepositorio.Fila> filas(String id) {
        ArgumentCaptor<List<MuestraRepositorio.Fila>> filas = ArgumentCaptor.forClass(List.class);
        verify(repositorio).guardar(eq(id), eq("la2"), any(), any(), any(), filas.capture(), eq(100));
        return filas.getValue();
    }

    private static List<Descargada> tres() {
        return List.of(descargada("LA2_1", 100), descargada("LA2_2", 100), descargada("LA2_3", 100));
    }

    private void guardadas(int veces) {
        verify(repositorio, times(veces)).guardar(anyString(), anyString(), any(), any(), any(), any(), anyInt());
    }

    @Test
    void soloEntranLasPartidasDeSoloDuoSinRemakeConDiezParticipantesValidos() {
        servicio(true).recibir(LA2, List.of(
                descargada("LA2_1", 100),
                descargada("LA2_2", detalle("LA2_2", 440, 100, i -> puuid("LA2_2", i), 10, false)),
                descargada("LA2_3", detalle("LA2_3", 420, 100, i -> puuid("LA2_3", i), 10, true)),
                descargada("LA2_4", detalle("LA2_4", 420, 100, i -> puuid("LA2_4", i), 9, false)),
                descargada("LA2_5", detalle("LA2_5", 420, 100, i -> i == 3 ? "BOT" : puuid("LA2_5", i), 10, false)),
                descargada("LA2_6", detalle("LA2_6", 420, 100, i -> puuid("LA2_6", i % 9), 10, false)),
                descargada("LA2_7", detalle("LA2_99", 100))), true);

        guardadas(1);
        verify(repositorio).guardar(eq("LA2_1"), eq("la2"), eq(LocalDate.of(2025, 12, 17)), eq("16.24"), any(), any(),
                eq(100));
        verify(riot, times(1)).cronologiaSiHayCupo(anyString(), any());
    }

    @Test
    void mapeaLosDiezYLosValoresMalformadosQuedanNulos() {
        String json = detalle("LA2_1", 100)
                .replaceFirst("\"teamPosition\":\"TOP\"", "\"teamPosition\":\"\"")
                .replaceFirst("\"summoner1Id\":4", "\"summoner1Id\":\"x\"")
                .replaceFirst("\"flex\":5010", "\"flex\":-1")
                .replaceFirst("\"style\":8400", "\"style\":1000000");

        servicio(true).recibir(LA2, List.of(descargada("LA2_1", json)), true);

        List<MuestraRepositorio.Fila> filas = filas("LA2_1");
        assertThat(filas).hasSize(10);
        PartidaParaMuestra.Participante primero = filas.get(0).participante();
        assertThat(primero.rol()).isNull();
        assertThat(primero.hechizo1()).isNull();
        assertThat(primero.hechizo2()).isEqualTo(14);
        assertThat(primero.fragmentos()).isNull();
        assertThat(primero.estiloSecundario()).isNull();
        assertThat(primero.runasPrincipales()).containsExactly(8005, 9111, 9104, 8014);
        PartidaParaMuestra.Participante ultimo = filas.get(9).participante();
        assertThat(ultimo.campeonId()).isEqualTo(109);
        assertThat(ultimo.rol()).isEqualTo("UTILITY");
        assertThat(ultimo.gano()).isFalse();
        assertThat(ultimo.estiloPrincipal()).isEqualTo(8000);
        assertThat(ultimo.estiloSecundario()).isEqualTo(8400);
        assertThat(ultimo.runasSecundarias()).containsExactly(8473, 8242);
        assertThat(ultimo.fragmentos()).containsExactly(5008, 5010, 5001);
    }

    @Test
    void elTierSaleDelSnapshotEnUnaSolaConsultaYElAusenteQuedaNulo() {
        when(repositorio.tiers(eq("la2"), anyCollection()))
                .thenReturn(Map.of(puuid("LA2_1", 2), "CHALLENGER", puuid("LA2_1", 7), "MASTER"));

        servicio(true).recibir(LA2, List.of(descargada("LA2_1", 100)), true);

        verify(repositorio, times(1)).tiers(anyString(), anyCollection());
        assertThat(filas("LA2_1")).extracting(MuestraRepositorio.Fila::tier)
                .containsExactly(null, null, "CHALLENGER", null, null, null, null, "MASTER", null, null);
    }

    @Test
    void lasHabilidadesYComprasVanAlParticipanteCorrecto() {
        conCronologia("LA2_1");

        servicio(true).recibir(LA2, List.of(descargada("LA2_1", 100)), true);

        List<MuestraRepositorio.Fila> filas = filas("LA2_1");
        for (int i = 0; i < 10; i++) {
            assertThat(filas.get(i).build().habilidades()).containsExactly(i % 4 + 1);
            assertThat(filas.get(i).build().compras())
                    .containsExactly(new PartidaParaMuestra.Compra(i + 1, 1001 + i, false));
        }
    }

    @Test
    void sinCupoDeCronologiaDejaDePedirYGuardaTodasSinBuild() {
        servicio(true).recibir(LA2, tres(), true);

        verify(riot, times(1)).cronologiaSiHayCupo(anyString(), any());
        guardadas(3);
        assertThat(filas("LA2_3")).allSatisfy(f -> assertThat(f.build()).isNull());
    }

    @Test
    void un429OCircuitoCortanLasCronologiasYUn404Un5xxOUnaRespuestaInvalidaNo() {
        for (RiotException corta : List.of(new RiotException.NoDisponible("HTTP 429", null, true),
                new RiotException.ClaveInvalida(403))) {
            org.mockito.Mockito.clearInvocations(riot, repositorio);
            org.mockito.Mockito.doThrow(corta).when(riot).cronologiaSiHayCupo(anyString(), any());
            servicio(true).recibir(LA2, tres(), true);
            verify(riot, times(1)).cronologiaSiHayCupo(anyString(), any());
            guardadas(3);
        }
        for (RiotException sigue : List.of(new RiotException.NoEncontrado(),
                new RiotException.NoDisponible("HTTP 503", null, false), new RiotException.RespuestaInvalida())) {
            org.mockito.Mockito.clearInvocations(riot, repositorio);
            org.mockito.Mockito.doThrow(sigue).when(riot).cronologiaSiHayCupo(anyString(), any());
            servicio(true).recibir(LA2, tres(), true);
            verify(riot, times(3)).cronologiaSiHayCupo(anyString(), any());
            guardadas(3);
        }
    }

    @Test
    void unaFallaAlGuardarNoSaleNiFrenaLasDemasYSeRegistraSinDatos(CapturedOutput salida) {
        when(repositorio.guardar(eq("LA2_2"), anyString(), any(), any(), any(), any(), anyInt()))
                .thenThrow(new DataIntegrityViolationException("INSERT ... LA2_2 " + puuid("LA2_2", 0)));

        assertThatCode(() -> servicio(true).recibir(LA2, tres(), true)).doesNotThrowAnyException();

        guardadas(3);
        assertThat(salida.getAll()).contains("guardadas=2", "fallas=1", "DataIntegrityViolationException")
                .doesNotContain("puuid-secreto").doesNotContain("LA2_2").doesNotContain("INSERT");

        when(repositorio.hayLugar(anyInt(), anyLong())).thenThrow(new IllegalStateException("base"));
        assertThatCode(() -> servicio(true).recibir(LA2, tres(), true)).doesNotThrowAnyException();
    }

    @Test
    void miraElTopeYLasYaGuardadasAntesDePedirCronologias() {
        conCronologia("LA2_1");

        servicio(true).recibir(LA2, List.of(descargada("LA2_1", 100)), true);

        var orden = inOrder(repositorio, riot);
        orden.verify(repositorio).hayLugar(100, DataSize.ofMegabytes(350).toBytes());
        orden.verify(repositorio).existentes(anyCollection());
        orden.verify(riot).cronologiaSiHayCupo("LA2_1", LA2);
        orden.verify(repositorio).guardar(anyString(), anyString(), any(), any(), any(), any(), anyInt());
    }

    @Test
    void unaPartidaYaMuestreadaNoPideCronologiaNiSeGuarda() {
        when(repositorio.existentes(anyCollection())).thenReturn(Set.of("LA2_1", "LA2_3"));

        servicio(true).recibir(LA2, tres(), true);

        verify(riot, times(1)).cronologiaSiHayCupo(anyString(), any());
        verify(riot).cronologiaSiHayCupo("LA2_2", LA2);
        guardadas(1);
    }

    @Test
    void conElInterruptorApagadoNoTocaLaBaseNiRiot() {
        servicio(false).recibir(LA2, tres(), true);

        verifyNoInteractions(riot, repositorio);
    }

    @Test
    void enElTopeNoPideNiGuardaYAvisaUnaSolaVez(CapturedOutput salida) {
        when(repositorio.hayLugar(anyInt(), anyLong())).thenReturn(false);
        MuestraApexService servicio = servicio(true);

        servicio.recibir(LA2, tres(), true);
        servicio.recibir(LA2, tres(), true);

        verifyNoInteractions(riot);
        guardadas(0);
        assertThat(salida.getAll()).containsOnlyOnce("Muestra Apex llena");

        // Se llena a mitad del ciclo: lo que falta no se pide.
        when(repositorio.hayLugar(anyInt(), anyLong())).thenReturn(true, true, false);
        servicio(true).recibir(LA2, tres(), true);
        verify(riot, times(1)).cronologiaSiHayCupo(anyString(), any());
        guardadas(1);
    }

    @Test
    void laRegionEsLaDeLaPartidaYSinPlataformaDelMismoClusterSeOmite() {
        when(repositorio.tiers(eq("la1"), anyCollection())).thenReturn(Map.of(puuid("LA1_1", 0), "MASTER"));
        when(repositorio.tiers(eq("la2"), anyCollection())).thenReturn(Map.of(puuid("LA1_1", 0), "CHALLENGER"));

        servicio(true).recibir(LA2, List.of(descargada("LA1_1", 100), descargada("EUW1_2", 100),
                descargada("XX9_3", 100)), true);

        guardadas(1);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MuestraRepositorio.Fila>> filas = ArgumentCaptor.forClass(List.class);
        verify(repositorio).guardar(eq("LA1_1"), eq("la1"), any(), any(), any(), filas.capture(), eq(100));
        assertThat(filas.getValue().get(0).tier()).isEqualTo("MASTER");
        verify(riot, times(1)).cronologiaSiHayCupo(anyString(), any());
        verify(riot).cronologiaSiHayCupo("LA1_1", Plataforma.LA1);
    }

    @Test
    void conElCicloCortadoGuardaLoDescargadoSinPedirCronologias() {
        servicio(true).recibir(LA2, tres(), false);

        verify(riot, never()).cronologiaSiHayCupo(anyString(), any());
        guardadas(3);
    }

    @Test
    void elParcheSonLosDosPrimerosNumerosDeLaVersion() {
        assertThat(MuestraApexService.parche("16.24.123.4567")).isEqualTo("16.24");
        assertThat(MuestraApexService.parche("16.1")).isEqualTo("16.1");
        assertThat(MuestraApexService.parche("cualquiera")).isNull();
        assertThat(MuestraApexService.parche(null)).isNull();
    }
}
