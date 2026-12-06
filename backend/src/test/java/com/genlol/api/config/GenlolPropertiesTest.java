package com.genlol.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

/** La configuración se lee de variables de entorno y falla con un mensaje claro si falta algo. */
class GenlolPropertiesTest {

    @Configuration
    @EnableConfigurationProperties(GenlolProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class, ValidationAutoConfiguration.class))
            .withUserConfiguration(Config.class);

    @Test
    void cargaLosValoresConfigurados() {
        runner.withPropertyValues(
                        "genlol.riot.api-key=clave",
                        "genlol.cors.allowed-origins=https://a.example,https://b.example")
                .run(context -> {
                    var props = context.getBean(GenlolProperties.class);
                    assertThat(props.riot().apiKey()).isEqualTo("clave");
                    assertThat(props.cors().allowedOrigins()).containsExactly("https://a.example", "https://b.example");
                    assertThat(props.riot().toString()).doesNotContain("clave");
                });
    }

    @Test
    void fallaSiFaltaLaClaveDeRiot() {
        runner.withPropertyValues("genlol.cors.allowed-origins=https://a.example")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("falta RIOT_API_KEY"));
    }

    @Test
    void fallaSiFaltanLosOrigenesDelFrontend() {
        runner.withPropertyValues("genlol.riot.api-key=clave")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("falta FRONTEND_ORIGINS"));
    }

    @Test
    void rechazaComodinesEnLosOrigenes() {
        runner.withPropertyValues("genlol.riot.api-key=clave", "genlol.cors.allowed-origins=*")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("sin comodines"));
    }
}
