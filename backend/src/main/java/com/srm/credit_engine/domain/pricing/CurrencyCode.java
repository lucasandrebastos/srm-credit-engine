package com.srm.credit_engine.domain.pricing;

import java.util.Locale;
import java.util.Optional;

public enum CurrencyCode {
    BRL,
    USD;

    public static CurrencyCode paymentCurrencyOf(String raw) {
        return raw == null || raw.isBlank() ? BRL : parse(raw, "paymentCurrency");
    }

    public static CurrencyCode parse(String raw, String field) {
        return find(raw).orElseThrow(() -> new IllegalArgumentException(field + " must be BRL or USD"));
    }

    public static Optional<CurrencyCode> find(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (CurrencyCode code : values()) {
            if (code.name().equals(normalized)) {
                return Optional.of(code);
            }
        }
        return Optional.empty();
    }
}
