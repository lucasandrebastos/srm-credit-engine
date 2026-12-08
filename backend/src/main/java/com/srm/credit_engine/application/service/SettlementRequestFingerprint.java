package com.srm.credit_engine.application.service;

import com.srm.credit_engine.domain.pricing.CurrencyCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class SettlementRequestFingerprint {

    private SettlementRequestFingerprint() {
    }

    public static String of(Long receivableId, CurrencyCode paymentCurrency) {
        String payload = receivableId + "|" + paymentCurrency.name();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
