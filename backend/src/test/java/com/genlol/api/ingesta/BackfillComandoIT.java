package com.genlol.api.ingesta;

import static org.assertj.core.api.Assertions.assertThat;

import com.genlol.api.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Con el perfil "backfill" (KAN-60, KAN-69) existe el comando y la app arranca sin servidor web. Con
 * --dry-run corre al arrancar sin escribir ni llamar a Riot (la URL de Riot no está simulada).
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles({"test", "backfill"})
// Flyway apagado en el perfil; acá se prende porque la base de Testcontainers puede estar vacía.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, args = {"--comando=build", "--dry-run"},
        properties = "spring.flyway.enabled=true")
class BackfillComandoIT {

    @Autowired
    ApplicationContext contexto;

    @Test
    void conElPerfilExisteElComandoYNoHayServidorWeb() {
        assertThat(contexto.getBeanNamesForType(BackfillComando.class)).hasSize(1);
        assertThat(contexto.getEnvironment().getProperty("spring.main.web-application-type")).isEqualTo("none");
        assertThat(contexto.getEnvironment().getProperty("genlol.evaluacion.recalculo.al-iniciar")).isEqualTo("false");
        assertThat(new org.springframework.core.io.ClassPathResource("application-backfill.yml").exists()).isTrue();
    }
}
