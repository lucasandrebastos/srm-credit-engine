package com.srm.credit_engine.domain.model;

import java.math.BigDecimal;
import java.util.Objects;

public class Receivable {

    private final Long id;
    private final String currency;
    private final BigDecimal faceValue;
    private final ReceivableType type;
    private final int termMonths;

    public Receivable(
            Long id,
            String currency,
            BigDecimal faceValue,
            ReceivableType type,
            int termMonths) {
        this.id = id;
        this.currency = normalizeCurrency(currency);
        if (faceValue == null || faceValue.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("faceValue must be greater than zero");
        }
        this.faceValue = faceValue;
        this.type = Objects.requireNonNull(type, "type is required");
        if (termMonths < 1) {
            throw new IllegalArgumentException("termMonths must be at least 1");
        }
        this.termMonths = termMonths;
    }

    private static String normalizeCurrency(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("currency is required");
        }
        String normalized = code.trim().toUpperCase();
        if (normalized.length() != 3) {
            throw new IllegalArgumentException("currency must be a 3-letter ISO code");
        }
        return normalized;
    }

    public Long getId() {
        return id;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getFaceValue() {
        return faceValue;
    }

    public ReceivableType getType() {
        return type;
    }

    public int getTermMonths() {
        return termMonths;
    }
}