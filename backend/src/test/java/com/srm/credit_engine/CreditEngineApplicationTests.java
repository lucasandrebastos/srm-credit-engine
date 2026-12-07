package com.srm.credit_engine;

import com.srm.credit_engine.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;

/**
 * Sobe o contexto completo contra um PostgreSQL real (mesma imagem do docker-compose),
 * executando as migrations Flyway e o ddl-auto=validate do Hibernate.
 */
class CreditEngineApplicationTests extends PostgresIntegrationTest {

	@Test
	void contextLoads() {
	}

}
