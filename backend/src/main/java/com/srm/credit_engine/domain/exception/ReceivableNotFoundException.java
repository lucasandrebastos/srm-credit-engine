package com.srm.credit_engine.domain.exception;

public class ReceivableNotFoundException extends RuntimeException {

    public ReceivableNotFoundException(Long receivableId) {
        super("Receivable not found: " + receivableId);
    }
}
