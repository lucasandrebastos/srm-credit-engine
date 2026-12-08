package com.srm.credit_engine.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Liquidação de um recebível: registro imutável com todos os insumos e resultados do cálculo.
 * Também é o registro de idempotência ({@code idempotencyKey} única + {@code requestHash}).
 * {@code id} é nulo até ser persistida.
 */
public record Settlement(
        Long id,
        Long receivableId,
        String paymentCurrency,
        int termMonths,
        BigDecimal baseRate,
        BigDecimal spreadRate,
        Long fxRateId,
        BigDecimal fxRateUsed,
        BigDecimal presentValueBrl,
        BigDecimal discountAmountBrl,
        BigDecimal settledAmount,
        String idempotencyKey,
        String requestHash,
        Instant settledAt) {

    public Settlement {
        Objects.requireNonNull(receivableId, "receivableId is required");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey is required");
        Objects.requireNonNull(requestHash, "requestHash is required");
        // O instante vem do relógio do servidor no caso de uso; sem valor padrão escondido aqui.
        Objects.requireNonNull(settledAt, "settledAt is required");
    }

    /** A mesma chave só pode ser reaproveitada para o mesmo pedido. */
    public boolean wasRequestedWith(String otherRequestHash) {
        return requestHash.equals(otherRequestHash);
    }
}
