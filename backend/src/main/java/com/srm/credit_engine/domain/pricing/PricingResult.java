package com.srm.credit_engine.domain.pricing;

import java.math.BigDecimal;

public record PricingResult(
        BigDecimal faceValueBrl,
        BigDecimal presentValueBrl,
        BigDecimal discountAmountBrl,
        CurrencyCode settlementCurrency,
        BigDecimal fxRateUsed,
        BigDecimal finalAmount
) {}
