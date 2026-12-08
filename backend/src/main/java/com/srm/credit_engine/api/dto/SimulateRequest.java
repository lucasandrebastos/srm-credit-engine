package com.srm.credit_engine.api.dto;

import com.srm.credit_engine.application.dto.SimulateCommand;
import com.srm.credit_engine.domain.model.ReceivableType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

public record SimulateRequest(
        @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal faceValue,
        @NotNull ReceivableType type,
        @NotNull LocalDate dueDate,
        @Pattern(regexp = "BRL|USD", message = "must be BRL or USD") String paymentCurrency) {

    public SimulateCommand toCommand() {
        return new SimulateCommand(faceValue, type, dueDate, paymentCurrency);
    }
}
