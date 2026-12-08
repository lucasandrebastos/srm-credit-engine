package com.srm.credit_engine.application.usecase;

import com.srm.credit_engine.application.dto.FxRateResult;
import com.srm.credit_engine.application.port.out.FxRateProvider;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Taxa vigente de um par num instante ({@code asOf} nulo = agora). */
@Service
public class GetLatestFxRateUseCase {

    private final FxRateProvider fxRateProvider;

    public GetLatestFxRateUseCase(FxRateProvider fxRateProvider) {
        this.fxRateProvider = Objects.requireNonNull(fxRateProvider);
    }

    public FxRateResult execute(String baseCurrency, String quoteCurrency, Instant asOf) {
        return FxRateResult.fromDomain(fxRateProvider.getLatestRate(baseCurrency, quoteCurrency, asOf));
    }
}
