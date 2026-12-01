package com.srm.credit_engine.domain.pricing;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

public abstract class CompoundDiscountPricingStrategy implements PricingStrategy {

    @Override
    public BigDecimal calculatePresentValueBrl(
            BigDecimal faceValue,
            BigDecimal baseRate,
            int termMonths
    ) {
        validateInputs(faceValue, baseRate, termMonths);

        BigDecimal monthlyRate = BigDecimal.ONE
                .add(baseRate, MathContext.DECIMAL128)
                .add(spreadRate(), MathContext.DECIMAL128);

        BigDecimal discountFactor = monthlyRate.pow(termMonths, MathContext.DECIMAL128);

        BigDecimal rawPresentValue = faceValue.divide(discountFactor, MathContext.DECIMAL128);

        return rawPresentValue.setScale(2, RoundingMode.HALF_EVEN);
    }

    private void validateInputs(BigDecimal faceValue, BigDecimal baseRate, int termMonths) {
        if (faceValue == null || faceValue.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("faceValue must be greater than zero");
        }
        if (baseRate == null || baseRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("baseRate must not be negative");
        }
        if (termMonths <= 0) {
            throw new IllegalArgumentException("termMonths must be greater than zero");
        }
    }
}
}
