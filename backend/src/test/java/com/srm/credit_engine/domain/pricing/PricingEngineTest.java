package com.srm.credit_engine.domain.pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Contrato entre o {@link PricingEngine} e as strategies: o engine não conhece a fórmula,
 * só orquestra deságio e conversão cambial a partir do valor presente que a strategy devolve.
 */
class PricingEngineTest {

    private static final BigDecimal BASE_RATE = new BigDecimal("0.01");

    /** Regra deliberadamente diferente de juros compostos: deságio fixo de 10% sobre o face. */
    private static final class FlatTenPercentStrategy implements PricingStrategy {
        @Override
        public ReceivableType supportedType() {
            return ReceivableType.DUPLICATA_MERCANTIL;
        }

        @Override
        public BigDecimal spreadRate() {
            return new BigDecimal("0.100");
        }

        @Override
        public BigDecimal calculatePresentValueBrl(BigDecimal faceValue, BigDecimal baseRate, int termMonths) {
            return faceValue.multiply(new BigDecimal("0.90")).setScale(2, RoundingMode.HALF_EVEN);
        }
    }

    @Test
    void shouldUseThePresentValueCalculatedByTheStrategy() {
        PricingEngine engine = new PricingEngine(BASE_RATE, List.of(new FlatTenPercentStrategy()));

        PricingResult result = engine.price(
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                null,
                3,
                CurrencyCode.USD,
                new BigDecimal("5.4321"));

        assertEquals(new BigDecimal("90000.00"), result.presentValueBrl());
        assertEquals(new BigDecimal("10000.00"), result.discountAmountBrl());
        assertEquals(new BigDecimal("0.100"), result.spreadRate());
        // 90000.00 / 5.4321 = 16568.178... -> 16568.18: a conversão parte do BRL que a strategy devolveu
        assertEquals(new BigDecimal("16568.18"), result.settledAmount());
    }

    @Test
    void shouldRejectReceivableTypeWithoutStrategy() {
        PricingEngine engine = new PricingEngine(BASE_RATE, List.of(new DuplicataMercantilStrategy()));

        assertThrows(IllegalArgumentException.class, () -> engine.price(
                ReceivableType.CHEQUE_PRE_DATADO,
                new BigDecimal("25000.00"),
                null,
                2,
                CurrencyCode.BRL,
                null));
    }

    @Test
    void shouldFailFastWhenTwoStrategiesClaimTheSameType() {
        List<PricingStrategy> duplicated = List.of(
                new DuplicataMercantilStrategy(), new FlatTenPercentStrategy());

        assertThrows(IllegalStateException.class, () -> new PricingEngine(BASE_RATE, duplicated));
    }

    @Test
    void shouldPropagateStrategyValidationOfInputs() {
        PricingEngine engine = new PricingEngine(BASE_RATE, List.of(new DuplicataMercantilStrategy()));

        assertThrows(IllegalArgumentException.class, () -> engine.price(
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                new BigDecimal("-0.01"),
                3,
                CurrencyCode.BRL,
                null));
    }
}
