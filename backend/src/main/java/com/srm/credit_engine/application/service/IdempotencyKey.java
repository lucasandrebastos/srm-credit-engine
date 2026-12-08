package com.srm.credit_engine.application.service;

/**
 * Chave de idempotência enviada pelo cliente (header Idempotency-Key), já normalizada.
 * O limite acompanha a coluna VARCHAR(128): sem ele, o valor estouraria a coluna e viraria 500.
 */
public record IdempotencyKey(String value) {

    public static final int MAX_LENGTH = 128;

    public IdempotencyKey {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("idempotencyKey is required");
        }
        value = value.trim();
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("idempotencyKey must have at most " + MAX_LENGTH + " characters");
        }
    }
}
