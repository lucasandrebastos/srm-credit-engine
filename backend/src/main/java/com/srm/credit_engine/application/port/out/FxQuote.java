package com.srm.credit_engine.application.port.out;

import java.math.BigDecimal;
import java.time.Instant;

public record FxQuote(String baseCurrency, String quoteCurrency, BigDecimal rate, Instant quotedAt) {
}
