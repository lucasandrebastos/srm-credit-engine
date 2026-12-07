package com.srm.credit_engine.domain.model;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Recebível a ser precificado. O valor de face é sempre em BRL (o título é emitido no Brasil);
 * apenas a moeda de pagamento da liquidação varia.
 */
public class Receivable {

    private final Long id;
    private final BigDecimal faceValueBrl;
    private final ReceivableType type;
    private final int termMonths;

    public Receivable(
            Long id,
            BigDecimal faceValueBrl,
            ReceivableType type,
            int termMonths) {
        this.id = id;
        if (faceValueBrl == null || faceValueBrl.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("faceValue must be greater than zero");
        }
        this.faceValueBrl = faceValueBrl;
        this.type = Objects.requireNonNull(type, "type is required");
        if (termMonths < 1) {
            throw new IllegalArgumentException("termMonths must be at least 1");
        }
        this.termMonths = termMonths;
    }

    public Long getId() {
        return id;
    }

    public BigDecimal getFaceValueBrl() {
        return faceValueBrl;
    }

    public ReceivableType getType() {
        return type;
    }

    public int getTermMonths() {
        return termMonths;
    }
}
