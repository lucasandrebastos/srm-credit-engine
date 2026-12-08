package com.srm.credit_engine.domain.pricing;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

public final class TermCalculator {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private TermCalculator() {
    }

    public static int termInMonths(Instant operationInstant, LocalDate dueDate) {
        Objects.requireNonNull(operationInstant, "operationInstant is required");
        if (dueDate == null) {
            throw new IllegalArgumentException("dueDate is required");
        }

        LocalDate operationDate = LocalDate.ofInstant(operationInstant, BUSINESS_ZONE);
        if (!dueDate.isAfter(operationDate)) {
            throw new IllegalArgumentException(
                    "dueDate must be after the operation date (" + operationDate + ")");
        }

        long fullMonths = ChronoUnit.MONTHS.between(operationDate, dueDate);
        boolean hasPartialMonth = operationDate.plusMonths(fullMonths).isBefore(dueDate);
        return Math.toIntExact(hasPartialMonth ? fullMonths + 1 : fullMonths);
    }
}
