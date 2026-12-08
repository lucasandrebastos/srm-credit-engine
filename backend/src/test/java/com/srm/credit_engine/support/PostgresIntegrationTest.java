package com.srm.credit_engine.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Base dos testes contra PostgreSQL real (migrations Flyway + ddl-auto=validate).
 * Sem Docker disponível, os testes são pulados explicitamente, não falham.
 *
 * <p>Liquidações são append-only (trigger da V2): os testes não limpam o banco; cada teste cria
 * seus próprios recebíveis e chaves de idempotência únicas.
 *
 * <p>As taxas de câmbio de fixture são históricas (1 a 90 dias antes do relógio de teste), para uma
 * classe não mudar a taxa "vigente" de outra. Por isso a janela de tolerância aqui é de 10 anos; o
 * bloqueio por taxa velha é provado avançando o relógio além dela.
 */
@SpringBootTest(properties = "app.fx.max-rate-age=" + PostgresIntegrationTest.TEST_MAX_RATE_AGE)
@Import(IntegrationTestConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class PostgresIntegrationTest {

    public static final String TEST_MAX_RATE_AGE = "P3650D";
}
