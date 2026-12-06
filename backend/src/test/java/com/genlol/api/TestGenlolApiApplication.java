package com.genlol.api;

import org.springframework.boot.SpringApplication;

/** Arranque local sin Neon: Postgres en Docker vía Testcontainers y perfil test. */
public class TestGenlolApiApplication {

    public static void main(String[] args) {
        SpringApplication.from(GenlolApiApplication::run)
                .with(TestcontainersConfiguration.class)
                .withAdditionalProfiles("test")
                .run(args);
    }
}
