package com.srm.credit_engine.domain.pricing;

import java.math.BigDecimal;

public record PricingResult(
        BigDecimal faceValueBrl,
        BigDecimal presentValueBrl,
        BigDecimal discountAmountBrl,
        BigDecimal baseRate,
        BigDecimal spreadRate,
        CurrencyCode settlementCurrency,
        BigDecimal fxRateApplied,
        BigDecimal settledAmount

) {}
