package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class FxRateService {

    private final FxRateProvider fxRateProvider;
    private final FxRateRefresher fxRateRefresher;

    public FxRateService(FxRateProvider fxRateProvider, FxRateRefresher fxRateRefresher) {
        this.fxRateProvider = fxRateProvider;
        this.fxRateRefresher = fxRateRefresher;
    }

    /** Busca a cotação USD/BRL no provedor externo e a registra como taxa vigente. */
    public FxRateResult refreshUsdBrl() {
        return FxRateResult.fromDomain(fxRateRefresher.refreshUsdBrl());
    }

    public record FxRateCommand(
            String baseCurrency,
            String quoteCurrency,
            BigDecimal rate,
            Instant validFrom) {
    }

    public record FxRateResult(
            Long id,
            String baseCurrency,
            String quoteCurrency,
            BigDecimal rate,
            Instant validFrom,
            Instant createdAt) {

        public static FxRateResult fromDomain(FxRate rate) {
            return new FxRateResult(
                    rate.getId(),
                    rate.getBaseCurrency(),
                    rate.getQuoteCurrency(),
                    rate.getRate(),
                    rate.getValidFrom(),
                    rate.getCreatedAt());
        }
    }

    public FxRateResult register(FxRateCommand command) {
        FxRate created = fxRateProvider.registerRate(
                command.baseCurrency(),
                command.quoteCurrency(),
                command.rate(),
                command.validFrom());
        return FxRateResult.fromDomain(created);
    }

    public FxRateResult latest(String baseCurrency, String quoteCurrency, Instant asOf) {
        FxRate rate = fxRateProvider.getLatestRate(baseCurrency, quoteCurrency, asOf);
        return FxRateResult.fromDomain(rate);
    }
}