package com.srm.credit_engine.domain.exception;

public class ReceivableAlreadySettledException extends RuntimeException {

    public ReceivableAlreadySettledException(Long receivableId) {
        super("Receivable already settled: " + receivableId);
    }

    public ReceivableAlreadySettledException(Long receivableId, Throwable cause) {
        super("Receivable already settled by a concurrent request: " + receivableId, cause);
    }
}
