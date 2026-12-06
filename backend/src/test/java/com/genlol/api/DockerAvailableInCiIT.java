package com.genlol.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.testcontainers.DockerClientFactory;

/**
 * Los tests de integración se saltean en local si no hay Docker; en la CI eso
 * dejaría la build en verde sin probar nada. Este test hace fallar la CI en ese caso.
 */
@EnabledIfEnvironmentVariable(named = "CI", matches = "true")
class DockerAvailableInCiIT {

    @Test
    void dockerEstaDisponibleEnLaCi() {
        assertThat(DockerClientFactory.instance().isDockerAvailable())
                .as("La CI necesita Docker para correr los tests de integración")
                .isTrue();
    }
}
