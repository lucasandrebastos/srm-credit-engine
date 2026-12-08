package com.srm.credit_engine.application;

/**
 * Chave de idempotência enviada pelo cliente (header Idempotency-Key), já normalizada.
 * O limite acompanha a coluna VARCHAR(128): sem ele, o valor estouraria a coluna e viraria 500.
 */
record IdempotencyKey(String value) {

    static final int MAX_LENGTH = 128;

    IdempotencyKey {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("idempotencyKey is required");
        }
        value = value.trim();
        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("idempotencyKey must have at most " + MAX_LENGTH + " characters");
        }
    }
}
