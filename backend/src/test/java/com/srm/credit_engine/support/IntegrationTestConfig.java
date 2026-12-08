package com.srm.credit_engine.support;

import com.srm.credit_engine.infrastructure.fx.LocalFxRateProvider;
import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
public class IntegrationTestConfig {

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

    @Bean
    @Primary
    GatedFxRateProvider gatedFxRateProvider(LocalFxRateProvider realProvider) {
        return new GatedFxRateProvider(realProvider);
    }
}
