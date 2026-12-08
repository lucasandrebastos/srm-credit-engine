package com.srm.credit_engine.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.domain.exception.FxRateUnavailableException;
import com.srm.credit_engine.domain.model.FxRate;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;

/** Janela de tolerância da taxa vigente: limites exatos e ausência de taxa. */
class CurrentFxRateResolverTest {

    private static final Instant NOW = Instant.parse("2026-12-07T16:00:00Z");
    private static final Duration MAX_AGE = Duration.ofHours(24);

    @Test
    void acceptsARateExactlyAtTheToleranceLimit() {
        FxRate rate = resolverWithLatest(NOW.minus(MAX_AGE)).usdBrlAt(NOW);

        assertThat(rate.getValidFrom()).isEqualTo(NOW.minus(MAX_AGE));
    }

    @Test
    void rejectsARateOneSecondOlderThanTheTolerance() {
        CurrentFxRateResolver resolver = resolverWithLatest(NOW.minus(MAX_AGE).minusSeconds(1));

        assertThatThrownBy(() -> resolver.usdBrlAt(NOW))
                .isInstanceOf(FxRateUnavailableException.class)
                .hasMessageContaining("older than PT24H");
    }

    @Test
    void missingRateIsUnavailableNotNotFound() {
        FxRateProvider empty = provider(null);

        assertThatThrownBy(() -> new CurrentFxRateResolver(empty, MAX_AGE).usdBrlAt(NOW))
                .isInstanceOf(FxRateUnavailableException.class)
                .hasMessage("No USD/BRL rate registered");
    }

    @Test
    void rejectsNonPositiveTolerance() {
        assertThatThrownBy(() -> new CurrentFxRateResolver(provider(null), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static CurrentFxRateResolver resolverWithLatest(Instant validFrom) {
        return new CurrentFxRateResolver(provider(validFrom), MAX_AGE);
    }

    private static FxRateProvider provider(Instant latestValidFrom) {
        return new FxRateProvider() {
            @Override
            public FxRate registerRate(String base, String quote, BigDecimal rate, Instant validFrom) {
                throw new UnsupportedOperationException();
            }

            @Override
            public FxRate getLatestRate(String base, String quote, Instant asOf) {
                if (latestValidFrom == null) {
                    throw new NoSuchElementException("none");
                }
                return new FxRate(1L, base, quote, new BigDecimal("5.4321"), latestValidFrom, latestValidFrom);
            }
        };
    }
}
