package com.srm.credit_engine.infrastructure.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import java.math.BigDecimal;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    static {
        // O contrato documentado precisa bater com o JacksonConfig: dinheiro trafega como string decimal.
        SpringDocUtils.getConfig().replaceWithSchema(BigDecimal.class,
                new StringSchema().format("decimal").example("92859.94"));
    }

    @Bean
    public OpenAPI creditEngineOpenApi() {
        return new OpenAPI().info(new Info()
                .title("SRM Credit Engine API")
                .version("v1")
                .description("Precificação e liquidação de recebíveis. Erros em application/problem+json"
                        + " (RFC 7807). Valores monetários são strings decimais."));
    }
}
