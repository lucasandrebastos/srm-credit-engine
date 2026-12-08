package com.srm.credit_engine.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "app.fx.max-rate-age=" + PostgresIntegrationTest.TEST_MAX_RATE_AGE)
@Import(IntegrationTestConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class PostgresIntegrationTest {

    public static final String TEST_MAX_RATE_AGE = "P3650D";
}
