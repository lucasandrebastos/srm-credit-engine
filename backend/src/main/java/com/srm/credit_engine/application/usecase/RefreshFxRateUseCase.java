package com.srm.credit_engine.application.usecase;

import com.srm.credit_engine.application.dto.FxRateResult;
import com.srm.credit_engine.application.service.FxRateRefresher;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Busca a cotação USD/BRL no provedor externo e a registra como taxa vigente. */
@Service
public class RefreshFxRateUseCase {

    private final FxRateRefresher fxRateRefresher;

    public RefreshFxRateUseCase(FxRateRefresher fxRateRefresher) {
        this.fxRateRefresher = Objects.requireNonNull(fxRateRefresher);
    }

    public FxRateResult execute() {
        return FxRateResult.fromDomain(fxRateRefresher.refreshUsdBrl());
    }
}
