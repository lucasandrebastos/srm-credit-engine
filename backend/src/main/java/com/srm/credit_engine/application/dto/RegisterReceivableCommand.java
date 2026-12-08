package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.time.LocalDate;

public record RegisterReceivableCommand(
        String assignorName,
        ReceivableType type,
        BigDecimal faceValue,
        LocalDate dueDate) {
}
