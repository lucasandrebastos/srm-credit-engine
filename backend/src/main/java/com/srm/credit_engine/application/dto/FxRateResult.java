package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.domain.model.FxRate;
import java.math.BigDecimal;
import java.time.Instant;

public record FxRateResult(
        Long id,
        String baseCurrency,
        String quoteCurrency,
        BigDecimal rate,
        Instant validFrom,
        Instant createdAt) {

    public static FxRateResult fromDomain(FxRate rate) {
        return new FxRateResult(
                rate.getId(),
                rate.getBaseCurrency(),
                rate.getQuoteCurrency(),
                rate.getRate(),
                rate.getValidFrom(),
                rate.getCreatedAt());
    }
}
