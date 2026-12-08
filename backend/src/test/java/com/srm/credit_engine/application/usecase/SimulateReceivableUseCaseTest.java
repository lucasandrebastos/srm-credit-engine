package com.srm.credit_engine.application.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.srm.credit_engine.application.dto.SimulateCommand;
import com.srm.credit_engine.application.dto.SimulationResult;
import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.application.service.CurrentFxRateResolver;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.domain.pricing.ChequePreDatadoStrategy;
import com.srm.credit_engine.domain.pricing.DuplicataMercantilStrategy;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SimulateReceivableUseCaseTest {

    private static final BigDecimal BASE_RATE = new BigDecimal("0.01");
    /** 15:00 UTC = 12:00 em São Paulo, data da operação 2026-12-07. */
    private static final Instant NOW = Instant.parse("2026-12-07T15:00:00Z");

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
                throw new UnsupportedOperationException("not used by simulation");
            }

            @Override
            public FxRate getLatestRate(
                    String baseCurrency,
                    String quoteCurrency,
                    Instant asOf) {
                capturedAsOf.set(asOf);

                BigDecimal rate = configuredFxRate.get();
                if (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new IllegalArgumentException("fxRate must be greater than zero");
                }
                return new FxRate(1L, baseCurrency, quoteCurrency, rate, asOf, asOf);
            }
        };

        useCase = new SimulateReceivableUseCase(
                pricingEngine,
                new CurrentFxRateResolver(fxRateProvider, Duration.ofHours(24)),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldMatchGoldenCaseC2FromDueDateWithoutQueryingFx() {
        SimulateCommand command = new SimulateCommand(
                new BigDecimal("25000.00"),
                ReceivableType.CHEQUE_PRE_DATADO,
                LocalDate.parse("2027-02-07"),
                null);

        SimulationResult result = useCase.execute(command);

        assertNull(capturedAsOf.get(), "BRL payment must not depend on an FX rate");
        assertEquals(2, result.termMonths());
        assertEquals("BRL", result.paymentCurrency());
        assertEquals(BigDecimal.ONE, result.fxRateApplied());
        assertEquals(new BigDecimal("25000.00"), result.faceValue());
        assertEquals(new BigDecimal("23337.77"), result.presentValue());
        assertEquals(new BigDecimal("1662.23"), result.discountAmount());
        assertEquals(new BigDecimal("23337.77"), result.convertedPresentValue());
    }

    @Test
    void shouldMatchGoldenCaseC3UsingServerClockForFxLookup() {
        SimulateCommand command = new SimulateCommand(
                new BigDecimal("100000.00"),
                ReceivableType.DUPLICATA_MERCANTIL,
                LocalDate.parse("2027-03-07"),
                "USD");

        SimulationResult result = useCase.execute(command);

        assertEquals(NOW, capturedAsOf.get());
        assertEquals(3, result.termMonths());
        assertEquals("USD", result.paymentCurrency());
        assertEquals(new BigDecimal("92859.94"), result.presentValue());
        assertEquals(new BigDecimal("7140.06"), result.discountAmount());
        assertEquals(new BigDecimal("5.4321"), result.fxRateApplied());
        assertEquals(new BigDecimal("17094.67"), result.convertedPresentValue());
    }

    @Test
    void shouldRoundPartialMonthUp() {
        // 2 meses e 1 dia -> 3 meses (premissa conservadora do SPEC §1.1)
        SimulateCommand command = new SimulateCommand(
                new BigDecimal("25000.00"),
                ReceivableType.CHEQUE_PRE_DATADO,
                LocalDate.parse("2027-02-08"),
                "BRL");

        SimulationResult result = useCase.execute(command);

        assertEquals(3, result.termMonths());
    }

    @Test
    void shouldRejectNullCommand() {
        assertThrows(NullPointerException.class, () -> useCase.execute(null));
    }

    @Test
    void shouldRejectNonPositiveFaceValue() {
        SimulateCommand command = new SimulateCommand(
                BigDecimal.ZERO,
                ReceivableType.DUPLICATA_MERCANTIL,
                LocalDate.parse("2027-03-07"),
                "BRL");

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(command));
    }

    @Test
    void shouldRejectDueDateNotAfterOperationDate() {
        SimulateCommand command = new SimulateCommand(
                new BigDecimal("10000.00"),
                ReceivableType.DUPLICATA_MERCANTIL,
                LocalDate.parse("2026-12-07"),
                "BRL");

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(command));
    }

    @Test
    void shouldRejectNonPositiveFxRateWhenSettlingInUsd() {
        configuredFxRate.set(BigDecimal.ZERO);
        SimulateCommand command = new SimulateCommand(
                new BigDecimal("100000.00"),
                ReceivableType.DUPLICATA_MERCANTIL,
                LocalDate.parse("2027-03-07"),
                "USD");

        assertThrows(IllegalArgumentException.class, () -> useCase.execute(command));
    }
}
