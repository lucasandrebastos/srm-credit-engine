package com.srm.credit_engine.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public class FxRate {

    private final Long id;
    private final String baseCurrency;
    private final String quoteCurrency;
    private final BigDecimal rate;
    private final Instant validFrom;
    private final Instant createdAt;

    public FxRate(
            Long id,
            String baseCurrency,
            String quoteCurrency,
            BigDecimal rate,
            Instant validFrom,
            Instant createdAt) {
        this.id = id;
        this.baseCurrency = normalizeCurrency(baseCurrency, "baseCurrency");
        this.quoteCurrency = normalizeCurrency(quoteCurrency, "quoteCurrency");
        if (this.baseCurrency.equals(this.quoteCurrency)) {
            throw new IllegalArgumentException("baseCurrency and quoteCurrency must be different");
        }
        if (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("rate must be greater than zero");
        }
        this.rate = rate;
        this.validFrom = Objects.requireNonNull(validFrom, "validFrom is required");
        this.createdAt = Objects.requireNonNullElseGet(createdAt, Instant::now);
    }



    private static String normalizeCurrency(String code, String fieldName) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required");
        }
        String normalized = code.trim().toUpperCase();
        if (normalized.length() != 3) {
            throw new IllegalArgumentException(fieldName + " must be a 3-letter ISO code");
        }
        return normalized;
    }

    public Long getId() {
        return id;
    }

    public String getBaseCurrency() {
        return baseCurrency;
    }

    public String getQuoteCurrency() {
        return quoteCurrency;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public Instant getValidFrom() {
        return validFrom;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
    public String getCurrencyPair() {
        return this.baseCurrency + "/" + this.quoteCurrency;
    }
}

