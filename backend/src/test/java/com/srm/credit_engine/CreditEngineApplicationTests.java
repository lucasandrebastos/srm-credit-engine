package com.srm.credit_engine;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Sobe o contexto completo contra um PostgreSQL real (mesma imagem do docker-compose),
 * executando as migrations Flyway e o ddl-auto=validate do Hibernate.
 * Sem Docker disponível o teste é pulado (skip explícito), não falha.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class CreditEngineApplicationTests {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Test
	void contextLoads() {
	}

}
