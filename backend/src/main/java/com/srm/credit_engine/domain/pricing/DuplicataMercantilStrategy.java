
package com.srm.credit_engine.domain.pricing;

import java.math.BigDecimal;

import com.srm.credit_engine.domain.model.ReceivableType;
import org.springframework.stereotype.Component;

@Component
public class DuplicataMercantilStrategy extends CompoundDiscountPricingStrategy {

    private static final BigDecimal SPREAD = new BigDecimal("0.015");

    @Override
    public ReceivableType supportedType() {
        return ReceivableType.DUPLICATA_MERCANTIL;
    }

    @Override
    public BigDecimal spreadRate() {
        return SPREAD;
    }
}
