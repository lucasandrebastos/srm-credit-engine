package com.srm.credit_engine.application.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record FxRateCommand(
        String baseCurrency,
        String quoteCurrency,
        BigDecimal rate,
        Instant validFrom) {
}
