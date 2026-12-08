package com.srm.credit_engine.application.port.out;

import java.time.Instant;

public record StatementCriteria(
        Instant fromInclusive,
        Instant toExclusive,
        String assignorContains,
        String paymentCurrency) {
}
