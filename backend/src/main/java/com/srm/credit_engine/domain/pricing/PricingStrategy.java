package com.srm.credit_engine.domain.pricing;

import com.srm.credit_engine.domain.model.ReceivableType;

import java.math.BigDecimal;

/**
 * Regra de precificação de um tipo de recebível. Incluir um tipo novo é criar uma implementação;
 * o {@link PricingEngine} não muda.
 */
public interface PricingStrategy {

    ReceivableType supportedType();

    /** Spread mensal do tipo, em fração (0.015 = 1,5% a.m.). Gravado na liquidação para auditoria. */
    BigDecimal spreadRate();

    /**
     * Valor presente em BRL, já arredondado para 2 casas com HALF_EVEN. O engine usa esse valor
     * arredondado tanto para o deságio quanto para a conversão cambial (premissa do golden case C3).
     *
     * @throws IllegalArgumentException se os insumos forem inválidos para esta regra
     */
    BigDecimal calculatePresentValueBrl(BigDecimal faceValue, BigDecimal baseRate, int termMonths);
}
