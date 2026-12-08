package com.srm.credit_engine.application.port.out;

import com.srm.credit_engine.domain.model.FxRate;
import java.math.BigDecimal;
import java.time.Instant;

public interface FxRateProvider {

    FxRate registerRate(String baseCurrency, String quoteCurrency, BigDecimal rate, Instant validFrom);

    FxRate getLatestRate(String baseCurrency, String quoteCurrency, Instant asOf);
}
