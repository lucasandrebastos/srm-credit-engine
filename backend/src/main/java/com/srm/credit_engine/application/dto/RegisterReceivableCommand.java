package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Cadastro de recebível cedido ao fundo (valor de face sempre em BRL). */
public record RegisterReceivableCommand(
        String assignorName,
        ReceivableType type,
        BigDecimal faceValue,
        LocalDate dueDate) {
}
