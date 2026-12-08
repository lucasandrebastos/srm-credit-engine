package com.srm.credit_engine.application.usecase;

import com.srm.credit_engine.application.dto.SimulateCommand;
import com.srm.credit_engine.application.dto.SimulationResult;
import com.srm.credit_engine.application.service.CurrentFxRateResolver;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import com.srm.credit_engine.domain.pricing.PricingResult;
import com.srm.credit_engine.domain.pricing.TermCalculator;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class SimulateReceivableUseCase {

    private final PricingEngine pricingEngine;
    private final CurrentFxRateResolver fxRateResolver;
    private final Clock clock;

    public SimulateReceivableUseCase(PricingEngine pricingEngine, CurrentFxRateResolver fxRateResolver, Clock clock) {
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.fxRateResolver = Objects.requireNonNull(fxRateResolver);
        this.clock = Objects.requireNonNull(clock);
    }

    public SimulationResult execute(SimulateCommand command) {
        Objects.requireNonNull(command, "command is required");

        Instant now = Instant.now(clock);
        int termMonths = TermCalculator.termInMonths(now, command.dueDate());

        CurrencyCode targetCurrency = CurrencyCode.paymentCurrencyOf(command.paymentCurrency());

        BigDecimal fxRateBrlPerUsd = null;
        if (targetCurrency == CurrencyCode.USD) {
            FxRate fxRate = fxRateResolver.usdBrlAt(now);
            fxRateBrlPerUsd = fxRate.getRate();
        }

        // Valor de face e prazo são validados pela strategy do tipo, a mesma regra da liquidação.
        PricingResult pricing = pricingEngine.price(
                command.type(),
                command.faceValue(),
                null,
                termMonths,
                targetCurrency,
                fxRateBrlPerUsd);

        return new SimulationResult(
                termMonths,
                pricing.faceValueBrl(),
                pricing.spreadRate(),
                pricing.presentValueBrl(),
                pricing.discountAmountBrl(),
                targetCurrency.name(),
                pricing.fxRateApplied(),
                pricing.settledAmount());
    }
}
