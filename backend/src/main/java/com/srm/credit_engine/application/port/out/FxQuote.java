package com.srm.credit_engine.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;

/** rate = quantas unidades de quoteCurrency valem 1 baseCurrency; quotedAt = vigência na origem. */
public record FxQuote(String baseCurrency, String quoteCurrency, BigDecimal rate, Instant quotedAt) {
}
