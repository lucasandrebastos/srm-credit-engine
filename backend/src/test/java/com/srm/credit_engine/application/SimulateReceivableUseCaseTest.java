package com.srm.credit_engine.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.srm.credit_engine.application.SimulateReceivableUseCase.SimulateCommand;
import com.srm.credit_engine.application.SimulateReceivableUseCase.SimulationResult;
import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.domain.pricing.ChequePreDatadoStrategy;
import com.srm.credit_engine.domain.pricing.DuplicataMercantilStrategy;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SimulateReceivableUseCaseTest {

    private static final BigDecimal BASE_RATE = new BigDecimal("0.01");

    private SimulateReceivableUseCase useCase;
    private AtomicReference<Instant> capturedAsOf;
    private AtomicReference<BigDecimal> configuredFxRate;

    @BeforeEach
    void setUp() {
        capturedAsOf = new AtomicReference<>();
        configuredFxRate = new AtomicReference<>(new BigDecimal("5.4321"));

        PricingEngine pricingEngine = new PricingEngine(
                BASE_RATE,
                List.of(new DuplicataMercantilStrategy(), new ChequePreDatadoStrategy()));

        FxRateProvider fxRateProvider = new FxRateProvider() {
            @Override
            public FxRate registerRate(
                    String baseCurrency,
                    String quoteCurrency,
                    BigDecimal rate,
                    Instant validFrom) {
                Instant effectiveValidFrom = validFrom != null ? validFrom : Instant.now();
                return new FxRate(
                        1L,
                        baseCurrency,
                        quoteCurrency,
                        rate,
                        effectiveValidFrom,
                        effectiveValidFrom
                );
            }

            @Override
            public FxRate getLatestRate(
                    String baseCurrency,
                    String quoteCurrency,
                    Instant asOf) {
                Instant effectiveAsOf = asOf != null ? asOf : Instant.now();
                capturedAsOf.set(effectiveAsOf);

                BigDecimal rate = configuredFxRate.get();
                if (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("fxRate must be greater than zero");
                }

                return new FxRate(
                        1L,
                        baseCurrency,
                        quoteCurrency,
                        rate,
                        effectiveAsOf,
                        effectiveAsOf
                );
            }
        };

        useCase = new SimulateReceivableUseCase(pricingEngine, fxRateProvider);
    }

    @Test
    void shouldSimulateBrlReceivableDefaultingPaymentCurrencyToOrigin() {
        SimulateCommand command = new SimulateCommand(
                "BRL",
                new BigDecimal("25000.00"),
                ReceivableType.CHEQUE_PRE_DATADO,
                2,
                null,
                null);

        SimulationResult result = useCase.execute(command);

        assertEquals("BRL", result.currency());
        assertEquals("BRL", result.paymentCurrency());
        assertEquals(2, result.termMonths());
        assertEquals(new BigDecimal("25000.00"), result.faceValue());
        assertEquals(new BigDecimal("23337.77"), result.presentValue());
        assertEquals(new BigDecimal("1662.23"), result.discountAmount());
        assertEquals(new BigDecimal("23337.77"), result.convertedPresentValue());
    }

    @Test
    void shouldSimulateCrossCurrencyUsdUsingProvidedAsOfTimestamp() {
        Instant referenceTime = Instant.parse("2026-12-07T15:00:00Z");
        SimulateCommand command = new SimulateCommand(
                "BRL",
                new BigDecimal("100000.00"),
                ReceivableType.DUPLICATA_MERCANTIL,
                3,
                "USD",
                referenceTime);

        SimulationResult result = useCase.execute(command);

        assertNotNull(capturedAsOf.get());
        assertEquals(referenceTime, capturedAsOf.get());
        assertEquals("BRL", result.currency());
        assertEquals("USD", result.paymentCurrency());
        assertEquals(new BigDecimal("92859.94"), result.presentValue());
        assertEquals(new BigDecimal("7140.06"), result.discountAmount());
        assertEquals(new BigDecimal("5.4321"), result.fxRateApplied());
        assertEquals(new BigDecimal("17094.67"), result.convertedPresentValue());
    }

    @Test
    void shouldRejectNullCommand() {
        assertThrows(NullPointerException.class, () -> useCase.execute(null));
    }

    @Test
    void shouldRejectNonPositiveFaceValue() {
        SimulateCommand command = new SimulateCommand(
                "BRL",
                BigDecimal.ZERO,
                ReceivableType.DUPLICATA_MERCANTIL,
                3,
                "BRL",
                null);

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(command));
    }

    @Test
    void shouldRejectTermMonthsLessThanOne() {
        SimulateCommand command = new SimulateCommand(
                "BRL",
                new BigDecimal("10000.00"),
                ReceivableType.DUPLICATA_MERCANTIL,
                0,
                "BRL",
                null);

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(command));
    }

    @Test
    void shouldRejectNonPositiveFxRateWhenSettlingInUsd() {
        configuredFxRate.set(BigDecimal.ZERO);
        SimulateCommand command = new SimulateCommand(
                "BRL",
                new BigDecimal("100000.00"),
                ReceivableType.DUPLICATA_MERCANTIL,
                3,
                "USD",
                Instant.now());

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(command));
    }
}