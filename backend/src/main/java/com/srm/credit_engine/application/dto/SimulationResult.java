package com.srm.credit_engine.application.dto;

import java.math.BigDecimal;

public record SimulationResult(
        int termMonths,
        BigDecimal faceValue,
        BigDecimal spreadRate,
        BigDecimal presentValue,
        BigDecimal discountAmount,
        String paymentCurrency,
        BigDecimal fxRateApplied,
        BigDecimal convertedPresentValue) {
}
