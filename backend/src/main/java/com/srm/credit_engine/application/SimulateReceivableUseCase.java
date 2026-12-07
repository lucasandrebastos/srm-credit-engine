package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import com.srm.credit_engine.domain.pricing.PricingResult;
import com.srm.credit_engine.domain.pricing.TermCalculator;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class SimulateReceivableUseCase {

    private final PricingEngine pricingEngine;
    private final FxRateProvider fxRateProvider;
    private final Clock clock;

    public SimulateReceivableUseCase(PricingEngine pricingEngine, FxRateProvider fxRateProvider, Clock clock) {
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.fxRateProvider = Objects.requireNonNull(fxRateProvider);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * O valor de face é sempre em BRL; {@code paymentCurrency} nulo ou vazio significa BRL.
     * O instante de referência (prazo e câmbio) é o relógio do servidor, como na liquidação,
     * para que o valor simulado seja o mesmo que será liquidado.
     */
    public record SimulateCommand(
            BigDecimal faceValue,
            ReceivableType type,
            LocalDate dueDate,
            String paymentCurrency) {
    }

    public record SimulationResult(
            int termMonths,
            BigDecimal faceValue,
            BigDecimal spreadRate,
            BigDecimal presentValue,
            BigDecimal discountAmount,
            String paymentCurrency,
            BigDecimal fxRateApplied,
            BigDecimal convertedPresentValue) {
    }

    public SimulationResult execute(SimulateCommand command) {
        Objects.requireNonNull(command, "command is required");

        Instant now = Instant.now(clock);
        int termMonths = TermCalculator.termInMonths(now, command.dueDate());

        Receivable receivable = new Receivable(
                null,
                command.faceValue(),
                command.type(),
                termMonths);

        CurrencyCode targetCurrency = (command.paymentCurrency() == null || command.paymentCurrency().isBlank())
                ? CurrencyCode.BRL
                : CurrencyCode.valueOf(command.paymentCurrency().trim().toUpperCase());

        BigDecimal fxRateBrlPerUsd = null;
        if (targetCurrency == CurrencyCode.USD) {
            FxRate fxRate = fxRateProvider.getLatestRate(
                    CurrencyCode.USD.name(),
                    CurrencyCode.BRL.name(),
                    now);
            fxRateBrlPerUsd = fxRate.getRate();
        }

        PricingResult pricing = pricingEngine.price(
                receivable.getType(),
                receivable.getFaceValueBrl(),
                null,
                receivable.getTermMonths(),
                targetCurrency,
                fxRateBrlPerUsd);

        return new SimulationResult(
                receivable.getTermMonths(),
                pricing.faceValueBrl(),
                pricing.spreadRate(),
                pricing.presentValueBrl(),
                pricing.discountAmountBrl(),
                targetCurrency.name(),
                pricing.fxRateApplied(),
                pricing.settledAmount());
    }
}
