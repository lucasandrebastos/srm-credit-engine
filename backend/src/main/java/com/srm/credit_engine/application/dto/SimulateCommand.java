package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * O valor de face é sempre em BRL; {@code paymentCurrency} nulo ou vazio significa BRL.
 * O instante de referência (prazo e câmbio) é o relógio do servidor, como na liquidação,
 * para que o valor simulado seja o mesmo que será liquidado.
 */
public record SimulateCommand(
        BigDecimal faceValue,
        ReceivableType type,
        LocalDate dueDate,
        String paymentCurrency) {
}
