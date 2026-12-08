package com.srm.credit_engine.domain.exception;

public class FxRateUnavailableException extends RuntimeException {

    public FxRateUnavailableException(String message) {
        super(message);
    }
}
