package com.srm.credit_engine.domain.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Garante que a taxa base vem da configuração (app.pricing.default-base-rate)
 * e não de um valor embutido no código.
 */
class PricingEngineConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    PricingEngine.class,
                    DuplicataMercantilStrategy.class,
                    ChequePreDatadoStrategy.class);

    @Test
    void shouldReadBaseRateFromApplicationYml() {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    PricingResult c1 = context.getBean(PricingEngine.class).price(
                            ReceivableType.DUPLICATA_MERCANTIL,
                            new BigDecimal("100000.00"),
                            null,
                            3,
                            CurrencyCode.BRL,
                            null);

                    assertThat(c1.baseRate()).isEqualByComparingTo("0.01");
                    assertThat(c1.presentValueBrl()).isEqualTo(new BigDecimal("92859.94"));
                });
    }

    @Test
    void shouldApplyOverriddenBaseRate() {
        runner.withPropertyValues("app.pricing.default-base-rate=0.02")
                .run(context -> {
                    PricingResult result = context.getBean(PricingEngine.class).price(
                            ReceivableType.DUPLICATA_MERCANTIL,
                            new BigDecimal("100000.00"),
                            null,
                            3,
                            CurrencyCode.BRL,
                            null);

                    assertThat(result.baseRate()).isEqualByComparingTo("0.02");
                });
    }

    @Test
    void shouldFailToStartWhenBaseRateIsNotConfigured() {
        runner.run(context -> assertThat(context).hasFailed());
    }
}
