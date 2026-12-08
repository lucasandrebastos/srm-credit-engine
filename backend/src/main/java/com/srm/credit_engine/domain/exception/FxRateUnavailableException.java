package com.srm.credit_engine.domain.exception;

/**
 * Não há taxa de câmbio utilizável para precificar: nenhuma registrada ou a mais recente está fora
 * da janela de tolerância. Operações em USD ficam bloqueadas; BRL segue funcionando.
 */
public class FxRateUnavailableException extends RuntimeException {

    public FxRateUnavailableException(String message) {
        super(message);
    }
}
