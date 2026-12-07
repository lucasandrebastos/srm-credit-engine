package com.srm.credit_engine.domain.exception;

/** A mesma Idempotency-Key chegou com um pedido diferente do que foi registrado. */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String idempotencyKey) {
        super("Idempotency-Key '" + idempotencyKey + "' was already used with different request parameters");
    }
}
