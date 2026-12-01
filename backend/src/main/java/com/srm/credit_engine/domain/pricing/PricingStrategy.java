package com.srm.credit_engine.domain.pricing;

import java.math.BigDecimal;

public interface PricingStrategy {

    ReceivableType supportedType();
    BigDecimal spreadRate();
    BigDecimal calculatePresentValueBrl(BigDecimal faceValue, BigDecimal baseRate, int termMonths);
}
