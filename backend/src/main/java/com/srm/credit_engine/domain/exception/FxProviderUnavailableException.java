package com.srm.credit_engine.domain.exception;

/** O provedor externo de cotações não respondeu com uma cotação válida após as tentativas. */
public class FxProviderUnavailableException extends RuntimeException {

    public FxProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
