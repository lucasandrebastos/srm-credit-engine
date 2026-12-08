package com.srm.credit_engine.application.port.out;

import java.time.Instant;

/**
 * Filtros do extrato já normalizados; null = sem filtro. O período é meio-aberto
 * [fromInclusive, toExclusive). assignorContains é buscado sem diferenciar maiúsculas e como texto
 * literal (sem curingas).
 */
public record StatementCriteria(
        Instant fromInclusive,
        Instant toExclusive,
        String assignorContains,
        String paymentCurrency) {
}
