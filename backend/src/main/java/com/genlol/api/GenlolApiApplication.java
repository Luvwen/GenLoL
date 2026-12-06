package com.genlol.api;

import com.genlol.api.config.RequiredEnvironment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class GenlolApiApplication {

    public static void main(String[] args) {
        RequiredEnvironment.verify(System.getenv());
        run(args);
    }

    static void run(String[] args) {
        SpringApplication.run(GenlolApiApplication.class, args);
    }
}
