package com.srm.credit_engine.domain.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CurrencyCodeTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void missingPaymentCurrencyMeansBrl(String raw) {
        assertThat(CurrencyCode.paymentCurrencyOf(raw)).isEqualTo(CurrencyCode.BRL);
    }

    @Test
    void parseAcceptsSurroundingSpacesAndLowerCase() {
        assertThat(CurrencyCode.paymentCurrencyOf(" usd ")).isEqualTo(CurrencyCode.USD);
    }

    @Test
    void unsupportedCurrencyNamesTheInputField() {
        assertThatThrownBy(() -> CurrencyCode.paymentCurrencyOf("EUR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("paymentCurrency must be BRL or USD");
        assertThatThrownBy(() -> CurrencyCode.parse("EUR", "currency"))
                .hasMessage("currency must be BRL or USD");
    }

    @Test
    void findDoesNotThrowOnFreeInput() {
        assertThat(CurrencyCode.find("xyz")).isEmpty();
        assertThat(CurrencyCode.find(null)).isEmpty();
        assertThat(CurrencyCode.find("brl")).contains(CurrencyCode.BRL);
    }
}
