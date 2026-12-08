package com.srm.credit_engine.application.service;

import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.domain.exception.FxRateUnavailableException;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import java.time.Duration;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CurrentFxRateResolver {

    private final FxRateProvider rateProvider;
    private final Duration maxRateAge;

    public CurrentFxRateResolver(
            FxRateProvider rateProvider, @Value("${app.fx.max-rate-age}") Duration maxRateAge) {
        this.rateProvider = Objects.requireNonNull(rateProvider);
        this.maxRateAge = Objects.requireNonNull(maxRateAge);
        if (maxRateAge.isNegative() || maxRateAge.isZero()) {
            throw new IllegalArgumentException("max-rate-age must be positive");
        }
    }

    public FxRate usdBrlAt(Instant now) {
        FxRate rate;
        try {
            rate = rateProvider.getLatestRate(CurrencyCode.USD.name(), CurrencyCode.BRL.name(), now);
        } catch (NoSuchElementException e) {
            throw new FxRateUnavailableException("No USD/BRL rate registered");
        }
        if (rate.getValidFrom().plus(maxRateAge).isBefore(now)) {
            throw new FxRateUnavailableException("Latest USD/BRL rate (valid from %s) is older than %s"
                    .formatted(rate.getValidFrom(), maxRateAge));
        }
        return rate;
    }
}
