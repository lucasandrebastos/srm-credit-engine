package com.srm.credit_engine.application.service;

import com.srm.credit_engine.domain.pricing.CurrencyCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Identidade de um pedido de liquidação, gravada junto da chave de idempotência. Cobre apenas o que
 * o cliente envia (não o instante nem a taxa), para que um retry com a mesma chave seja reconhecido.
 *
 * <p>O formato ({@code receivableId|MOEDA} em SHA-256 hex) é persistido: mudá-lo faz replays de
 * liquidações já gravadas virarem conflito de chave.
 */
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
