package com.genlol.api.riot;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Prueba manual contra la Riot API real (consume cuota de la clave). Solo corre con
 * {@code RIOT_SMOKE=true} y {@code RIOT_API_KEY} definidas; nunca en la CI.
 */
@EnabledIfEnvironmentVariable(named = "RIOT_SMOKE", matches = "true")
class RiotClientRealIT {

    // Riot ID público y conocido (jugador profesional).
    private static final RiotId CONOCIDO = RiotId.parsear("Hide on bush#KR1");

    private final RiotClient cliente = new RiotClient(System.getenv("RIOT_API_KEY"),
            new RiotClienteProperties("https://{host}.api.riotgames.com", Duration.ofSeconds(3), Duration.ofSeconds(10),
                    3, Duration.ofMillis(500), Duration.ofSeconds(8), Duration.ofSeconds(130),
                    List.of(new RiotClienteProperties.Limite(20, Duration.ofSeconds(1)),
                            new RiotClienteProperties.Limite(100, Duration.ofSeconds(120))),
                    5, Duration.ofSeconds(30)),
            Clock.systemUTC(), Dormidor.REAL);

    @Test
    void resuelveElRiotIdDesdeTodasLasRegiones() {
        String puuid = null;
        for (Plataforma plataforma : Plataforma.values()) {
            CuentaRiot cuenta = cliente.cuentaPorRiotId(CONOCIDO, plataforma);
            assertThat(cuenta.puuid()).isNotBlank();
            if (puuid != null) {
                assertThat(cuenta.puuid()).isEqualTo(puuid);
            }
            puuid = cuenta.puuid();
        }

        // Match-v5 responde en los cuatro clusters (fuera de KR, la lista viene vacía).
        for (Plataforma plataforma : List.of(Plataforma.KR, Plataforma.LA2, Plataforma.EUW1, Plataforma.OC1)) {
            assertThat(cliente.idsDePartidas(puuid, plataforma, 0, 1)).isNotNull();
        }
        List<String> ids = cliente.idsDePartidas(puuid, Plataforma.KR, 0, 1);
        assertThat(ids).isNotEmpty();
        PartidaRiot partida = cliente.partida(ids.getFirst(), Plataforma.KR);
        assertThat(partida.info().participants()).anySatisfy(p -> assertThat(p.puuid()).isNotBlank());
        System.out.println("REAL OK: 15 regiones, partida " + ids.getFirst() + " con "
                + partida.info().participants().size() + " participantes, cola " + partida.info().queueId());
    }
}
