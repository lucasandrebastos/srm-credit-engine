package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.Settlement;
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

    public static SettlementResult from(Settlement s) {
        return new SettlementResult(
                s.id(),
                s.receivableId(),
                ReceivableStatus.SETTLED.name(),
                s.paymentCurrency(),
                s.termMonths(),
                s.baseRate(),
                s.spreadRate(),
                s.fxRateId(),
                s.fxRateUsed(),
                s.presentValueBrl(),
                s.discountAmountBrl(),
                s.settledAmount(),
                s.settledAt());
    }
}
