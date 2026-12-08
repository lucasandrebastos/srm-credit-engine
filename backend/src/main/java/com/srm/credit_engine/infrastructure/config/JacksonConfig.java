package com.srm.credit_engine.infrastructure.config;

import java.math.BigDecimal;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * Valores monetários saem como string ("92859.94"), não como número JSON. Um cliente JavaScript
 * converte número JSON em double e pode perder precisão. toPlainString evita notação científica
 * ("1E+2"). A entrada continua aceitando número ou string.
 */
@Configuration
public class JacksonConfig {

    @Bean
    public SimpleModule bigDecimalAsPlainStringModule() {
        SimpleModule module = new SimpleModule("BigDecimalAsPlainString");
        module.addSerializer(BigDecimal.class, new BigDecimalPlainStringSerializer());
        return module;
    }

    static final class BigDecimalPlainStringSerializer extends ValueSerializer<BigDecimal> {
        @Override
        public void serialize(BigDecimal value, JsonGenerator gen, SerializationContext ctxt) {
            gen.writeString(value.toPlainString());
        }
    }
}
