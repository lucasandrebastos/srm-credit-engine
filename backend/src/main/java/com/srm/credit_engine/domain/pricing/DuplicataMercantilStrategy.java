package com.srm.credit_engine.domain.pricing;

@Component
public class DuplicataMercantilStrategy extends CompoundDiscountPricingStrategy {

    private static final BigDecimal SPREAD = new BigDecimal("0.015"); // 1,5% a.m.

    @Override
    public ReceivableType supportedType() {
        return ReceivableType.DUPLICATA_MERCANTIL;
    }

    @Override
    public BigDecimal spreadRate() {
        return SPREAD;
    }
