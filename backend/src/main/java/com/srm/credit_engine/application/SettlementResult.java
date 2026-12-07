package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.infrastructure.persistence.SettlementJpaEntity;
import java.math.BigDecimal;
import java.time.Instant;

/** Liquidação registrada, com todos os insumos do cálculo (auditoria). */
public record SettlementResult(
        Long settlementId,
        Long receivableId,
        String status,
        String paymentCurrency,
        int termMonths,
        BigDecimal baseRate,
        BigDecimal spreadRate,
        Long fxRateId,
        BigDecimal fxRateUsed,
        BigDecimal presentValueBrl,
        BigDecimal discountAmountBrl,
        BigDecimal settledAmount,
        Instant settledAt) {

    static SettlementResult from(SettlementJpaEntity s) {
        return new SettlementResult(
                s.getId(),
                s.getReceivableId(),
                ReceivableStatus.SETTLED.name(),
                s.getPaymentCurrency(),
                s.getTermMonths(),
                s.getBaseRate(),
                s.getSpreadRate(),
                s.getFxRateId(),
                s.getFxRateUsed(),
                s.getPresentValueBrl(),
                s.getDiscountAmountBrl(),
                s.getSettledAmount(),
                s.getSettledAt());
    }
}
