package com.srm.credit_engine.application.port.out;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Linha do extrato: liquidação junto com os dados do recebível liquidado. */
public record StatementEntry(
        Long settlementId,
        Long receivableId,
        String assignorName,
        ReceivableType receivableType,
        BigDecimal faceValue,
        LocalDate dueDate,
        String paymentCurrency,
        int termMonths,
        BigDecimal baseRate,
        BigDecimal spreadRate,
        BigDecimal fxRateUsed,
        BigDecimal presentValueBrl,
        BigDecimal discountAmountBrl,
        BigDecimal settledAmount,
        Instant settledAt) {
}
