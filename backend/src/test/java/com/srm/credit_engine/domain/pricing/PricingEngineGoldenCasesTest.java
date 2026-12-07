package com.srm.credit_engine.domain.pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PricingEngineGoldenCasesTest {

    private static final BigDecimal BASE_RATE = new BigDecimal("0.01"); // 1,00% a.m.
    private PricingEngine pricingEngine;

    @BeforeEach
    void setUp() {
        List<PricingStrategy> strategies = List.of(
                new DuplicataMercantilStrategy(),
                new ChequePreDatadoStrategy()
        );
        pricingEngine = new PricingEngine(BASE_RATE, strategies);
    }

    @Test
    void shouldMatchGoldenCaseC1_DuplicataBrl3Months() {
        PricingResult result = pricingEngine.price(
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                BASE_RATE,
                3,
                CurrencyCode.BRL,
                null
        );

        assertEquals(new BigDecimal("92859.94"), result.presentValueBrl());
        assertEquals(new BigDecimal("7140.06"), result.discountAmountBrl());
        assertEquals(new BigDecimal("92859.94"), result.settledAmount());
    }

    @Test
    void shouldMatchGoldenCaseC2_ChequeBrl2Months() {
        PricingResult result = pricingEngine.price(
                ReceivableType.CHEQUE_PRE_DATADO,
                new BigDecimal("25000.00"),
                BASE_RATE,
                2,
                CurrencyCode.BRL,
                null
        );

        assertEquals(new BigDecimal("23337.77"), result.presentValueBrl());
        assertEquals(new BigDecimal("1662.23"), result.discountAmountBrl());
        assertEquals(new BigDecimal("23337.77"), result.settledAmount());
    }

    @Test
    void shouldMatchGoldenCaseC3_DuplicataUsd3Months() {
        PricingResult result = pricingEngine.price(
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                BASE_RATE,
                3,
                CurrencyCode.USD,
                new BigDecimal("5.4321")
        );

        assertEquals(new BigDecimal("92859.94"), result.presentValueBrl());
        assertEquals(new BigDecimal("7140.06"), result.discountAmountBrl());
        assertEquals(new BigDecimal("17094.67"), result.settledAmount());
    }
}