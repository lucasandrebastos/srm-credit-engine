package com.srm.credit_engine.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.PricingResult;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SettlementTest {

    private static final Instant SETTLED_AT = Instant.parse("2026-12-07T15:00:00Z");

    @Test
    void createRoundsHalfEvenOnlyAtTheEnd() {
        PricingResult pricing = new PricingResult(
                new BigDecimal("1000.00"),
                new BigDecimal("957.125"),        // empate: HALF_EVEN arredonda para o par
                new BigDecimal("42.875"),
                new BigDecimal("0.01"),
                new BigDecimal("0.0150000004"),
                CurrencyCode.BRL,
                BigDecimal.ONE,
                new BigDecimal("957.135"));

        Settlement settlement = Settlement.create(7L, 3, pricing, null, "key", "hash", SETTLED_AT);

        assertThat(settlement.id()).isNull();
        assertThat(settlement.paymentCurrency()).isEqualTo("BRL");
        assertThat(settlement.presentValueBrl()).isEqualByComparingTo("957.12").hasScaleOf(2);
        assertThat(settlement.discountAmountBrl()).isEqualByComparingTo("42.88");
        assertThat(settlement.settledAmount()).isEqualByComparingTo("957.14");
        assertThat(settlement.baseRate()).hasScaleOf(6);
        assertThat(settlement.spreadRate()).isEqualTo(new BigDecimal("0.015000"));
        assertThat(settlement.fxRateUsed()).isEqualTo(new BigDecimal("1.000000"));
        assertThat(settlement.fxRateId()).isNull();
    }

    @Test
    void usdSettlementRecordsTheRateUsedAndItsSource() {
        PricingResult pricing = new PricingResult(
                new BigDecimal("1000.00"), new BigDecimal("950.00"), new BigDecimal("50.00"),
                new BigDecimal("0.01"), new BigDecimal("0.015"), CurrencyCode.USD,
                new BigDecimal("5.432100"), new BigDecimal("174.89"));

        Settlement settlement = Settlement.create(7L, 3, pricing, 99L, "key", "hash", SETTLED_AT);

        assertThat(settlement.paymentCurrency()).isEqualTo("USD");
        assertThat(settlement.fxRateId()).isEqualTo(99L);
        assertThat(settlement.fxRateUsed()).isEqualTo(new BigDecimal("5.432100"));
    }

    @Test
    void sameKeyIsAReplayOnlyForTheSameRequest() {
        PricingResult pricing = new PricingResult(
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                CurrencyCode.BRL, BigDecimal.ONE, BigDecimal.TEN);
        Settlement settlement = Settlement.create(7L, 1, pricing, null, "key", "hash-a", SETTLED_AT);

        assertThat(settlement.wasRequestedWith("hash-a")).isTrue();
        assertThat(settlement.wasRequestedWith("hash-b")).isFalse();
    }
}
