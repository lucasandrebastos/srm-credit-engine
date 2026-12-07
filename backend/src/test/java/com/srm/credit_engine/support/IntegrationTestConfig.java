package com.srm.credit_engine.support;

import com.srm.credit_engine.infrastructure.fx.LocalFxRateProvider;
import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Infra compartilhada dos testes de integração. O container é um bean: o contexto Spring (e com ele
 * um único PostgreSQL) é reaproveitado por todas as classes que usam esta configuração.
 */
@TestConfiguration(proxyBeanMethods = false)
public class IntegrationTestConfig {

    /** 16:00 UTC = 13:00 em São Paulo; data da operação 2026-12-07. */
    public static final Instant BASE_INSTANT = Instant.parse("2026-12-07T16:00:00Z");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:16-alpine");
    }

    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock(BASE_INSTANT);
    }

    /** Transparente enquanto não for armado; só os testes de concorrência usam a barreira. */
    @Bean
    @Primary
    GatedFxRateProvider gatedFxRateProvider(LocalFxRateProvider realProvider) {
        return new GatedFxRateProvider(realProvider);
    }
}
