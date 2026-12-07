package com.srm.credit_engine.domain.exception;

/** O recebível já tem liquidação; uma segunda seria pagamento em duplicidade. */
public class ReceivableAlreadySettledException extends RuntimeException {

    public ReceivableAlreadySettledException(Long receivableId) {
        super("Receivable already settled: " + receivableId);
    }

    /** Usado quando outra requisição venceu a disputa concorrente; a causa registra o mecanismo. */
    public ReceivableAlreadySettledException(Long receivableId, Throwable cause) {
        super("Receivable already settled by a concurrent request: " + receivableId, cause);
    }
}
