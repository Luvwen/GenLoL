package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.TestcontainersConfiguration;
import com.genlol.api.riot.Plataforma;
import com.genlol.api.riot.RiotId;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Prueba manual: importación inicial contra la Riot API real, guardando en un Postgres local
 * (Testcontainers, no Neon). Consume cuota; solo corre con {@code RIOT_SMOKE=true} y RIOT_API_KEY.
 */
@EnabledIfEnvironmentVariable(named = "RIOT_SMOKE", matches = "true")
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(properties = "genlol.riot.api-key=${RIOT_API_KEY}")
class ImportacionRealIT {

    @Autowired
    ImportacionService importacion;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void importaLasVeintePartidasDeUnPerfilReal() {
        long inicio = System.nanoTime();
        var resultado = importacion.importarPrimeraVez(RiotId.parsear("Hide on bush#KR1"), Plataforma.KR);
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        int guardadas = jdbc.queryForObject("SELECT count(*) FROM participante WHERE perfil_id = ?", Integer.class,
                resultado.perfilId());
        System.out.println("REAL OK: " + resultado.partidasNuevas() + " partidas nuevas, " + guardadas
                + " guardadas del Perfil, en " + ms + " ms");
        assertThat(guardadas).isEqualTo(20);
    }
}
