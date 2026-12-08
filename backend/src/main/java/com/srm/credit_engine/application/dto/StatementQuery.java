package com.srm.credit_engine.application.dto;

import java.time.LocalDate;

public record StatementQuery(
        LocalDate from,
        LocalDate to,
        String assignor,
        String paymentCurrency,
        int page,
        int size) {
}
