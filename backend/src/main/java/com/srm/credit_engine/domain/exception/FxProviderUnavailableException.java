package com.srm.credit_engine.domain.exception;

public class FxProviderUnavailableException extends RuntimeException {

    public FxProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
