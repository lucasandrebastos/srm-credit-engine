package com.srm.credit_engine.domain.model;

import com.srm.credit_engine.domain.pricing.PricingResult;
import java.math.BigDecimal;
import java.math.RoundingMode;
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

    /** Escala das taxas gravadas; a taxa de câmbio entra na precificação já nesta escala. */
    public static final int RATE_SCALE = 6;
    private static final int MONEY_SCALE = 2;

    /**
     * Registra o resultado de uma precificação. O arredondamento HALF_EVEN acontece só aqui, no
     * final, sobre os valores calculados com precisão total.
     *
     * @param fxRateId taxa de câmbio usada; null quando o pagamento é em BRL
     */
    public static Settlement create(
            Long receivableId,
            int termMonths,
            PricingResult pricing,
            Long fxRateId,
            String idempotencyKey,
            String requestHash,
            Instant settledAt) {
        return new Settlement(
                null,
                receivableId,
                pricing.settlementCurrency().name(),
                termMonths,
                rate(pricing.baseRate()),
                rate(pricing.spreadRate()),
                fxRateId,
                rate(pricing.fxRateApplied()),
                money(pricing.presentValueBrl()),
                money(pricing.discountAmountBrl()),
                money(pricing.settledAmount()),
                idempotencyKey,
                requestHash,
                settledAt);
    }

    private static BigDecimal rate(BigDecimal value) {
        return value.setScale(RATE_SCALE, RoundingMode.HALF_EVEN);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_EVEN);
    }

    /** A mesma chave só pode ser reaproveitada para o mesmo pedido. */
    public boolean wasRequestedWith(String otherRequestHash) {
        return requestHash.equals(otherRequestHash);
    }
}
