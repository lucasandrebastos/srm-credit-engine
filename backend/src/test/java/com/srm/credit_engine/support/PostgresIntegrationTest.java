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
 */
@SpringBootTest
@Import(IntegrationTestConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class PostgresIntegrationTest {
}
