package com.srm.credit_engine.domain.pricing;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
public class ChequePreDatadoStrategy extends CompoundDiscountPricingStrategy {

    private static final BigDecimal SPREAD = new BigDecimal("0.025"); // 2,5% a.m.

    @Override
    public ReceivableType supportedType() {
        return ReceivableType.CHEQUE_PRE_DATADO;
    }

    @Override
    public BigDecimal spreadRate() {
        return SPREAD;
    }
}