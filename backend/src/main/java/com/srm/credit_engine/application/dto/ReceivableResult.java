package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record ReceivableResult(
        Long id,
        String assignorName,
        ReceivableType type,
        BigDecimal faceValue,
        LocalDate dueDate,
        ReceivableStatus status,
        Instant createdAt) {

    public static ReceivableResult from(Receivable receivable) {
        return new ReceivableResult(
                receivable.getId(),
                receivable.getAssignorName(),
                receivable.getType(),
                receivable.getFaceValueBrl(),
                receivable.getDueDate(),
                receivable.getStatus(),
                receivable.getCreatedAt());
    }
}
