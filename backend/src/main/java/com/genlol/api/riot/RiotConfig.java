package com.genlol.api.riot;

import java.time.Clock;

import com.genlol.api.config.GenlolProperties;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class RiotConfig {

    @Bean
    RiotClient riotClient(GenlolProperties genlol, RiotClienteProperties cliente) {
        return new RiotClient(genlol.riot().apiKey(), cliente, Clock.systemUTC(), Dormidor.REAL);
    }
}
