package com.srm.credit_engine.api.dto;

import com.srm.credit_engine.application.dto.RegisterReceivableCommand;
import com.srm.credit_engine.domain.model.ReceivableType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Limites alinhados ao schema: assignor_name VARCHAR(160), face_value NUMERIC(19,2). */
public record RegisterReceivableRequest(
        @NotBlank @Size(max = 160) String assignorName,
        @NotNull ReceivableType type,
        @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal faceValue,
        @NotNull LocalDate dueDate) {

    public RegisterReceivableCommand toCommand() {
        return new RegisterReceivableCommand(assignorName, type, faceValue, dueDate);
    }
}
