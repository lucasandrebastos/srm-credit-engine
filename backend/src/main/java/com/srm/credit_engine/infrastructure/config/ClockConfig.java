package com.srm.credit_engine.infrastructure.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Relógio único da aplicação (UTC). Injetado nos casos de uso para que o instante de
 * liquidação seja definido pelo servidor e possa ser fixado nos testes.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
