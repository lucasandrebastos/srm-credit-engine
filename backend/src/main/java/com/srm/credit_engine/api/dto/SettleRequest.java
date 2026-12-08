package com.srm.credit_engine.api.dto;

import com.srm.credit_engine.application.dto.SettleCommand;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** A chave de idempotência vem no header Idempotency-Key, não no corpo. */
public record SettleRequest(
        @NotNull @Positive Long receivableId,
        @Pattern(regexp = "BRL|USD", message = "must be BRL or USD") String paymentCurrency) {

    public SettleCommand toCommand(String idempotencyKey) {
        return new SettleCommand(idempotencyKey, receivableId, paymentCurrency);
    }
}
