package com.srm.credit_engine.application.dto;

public record SettleCommand(
        String idempotencyKey,
        Long receivableId,
        String paymentCurrency) {
}
