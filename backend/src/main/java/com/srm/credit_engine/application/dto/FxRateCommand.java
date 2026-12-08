package com.srm.credit_engine.application.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Cadastro manual de taxa; {@code validFrom} nulo significa agora. */
public record FxRateCommand(
        String baseCurrency,
        String quoteCurrency,
        BigDecimal rate,
        Instant validFrom) {
}
