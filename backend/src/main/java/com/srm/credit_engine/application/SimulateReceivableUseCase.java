package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import com.srm.credit_engine.domain.pricing.PricingResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;

@Service
public class SimulateReceivableUseCase {

    private final PricingEngine pricingEngine;
    private final FxRateProvider fxRateProvider;

    public SimulateReceivableUseCase(PricingEngine pricingEngine, FxRateProvider fxRateProvider) {
        this.pricingEngine = pricingEngine;
        this.fxRateProvider = fxRateProvider;
    }

    public record SimulateCommand(
            String currency,
            BigDecimal faceValue,
            ReceivableType type,
            int termMonths,
            String paymentCurrency,
            Instant asOf) {
    }

    public record SimulationResult(
            String currency,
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

        Receivable receivable = new Receivable(
                null,
                command.currency(),
                command.faceValue(),
                command.type(),
                command.termMonths());

        CurrencyCode originCurrency = CurrencyCode.valueOf(receivable.getCurrency());
        CurrencyCode targetCurrency = (command.paymentCurrency() == null || command.paymentCurrency().isBlank())
                ? originCurrency
                : CurrencyCode.valueOf(command.paymentCurrency().trim().toUpperCase());

        BigDecimal fxRateBrlPerUsd = null;
        if (!originCurrency.equals(targetCurrency)) {
            Instant referenceTime = command.asOf() != null ? command.asOf() : Instant.now();
            FxRate fxRate = fxRateProvider.getLatestRate(
                    CurrencyCode.USD.name(),
                    CurrencyCode.BRL.name(),
                    referenceTime);
            fxRateBrlPerUsd = fxRate.getRate();
        }

        PricingResult pricing = pricingEngine.price(
                receivable.getType(),
                receivable.getFaceValue(),
                null,
                receivable.getTermMonths(),
                targetCurrency,
                fxRateBrlPerUsd);

        return new SimulationResult(
                receivable.getCurrency(),
                receivable.getTermMonths(),
                pricing.faceValueBrl(),
                pricing.spreadRate(),
                pricing.presentValueBrl(),
                pricing.discountAmountBrl(),
                targetCurrency.name(),
                pricing.fxRateApplied(),
                pricing.settledAmount());
}}
