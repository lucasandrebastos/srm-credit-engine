package com.srm.credit_engine.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.srm.credit_engine.domain.pricing.CurrencyCode;
import org.junit.jupiter.api.Test;

/**
 * O hash é persistido com cada liquidação: se o formato mudar, replays legítimos de liquidações
 * antigas viram 422. Valores de referência calculados fora do Java ({@code printf '1|BRL' | sha256sum}).
 */
class SettlementRequestFingerprintTest {

    @Test
    void matchesThePersistedFormat() {
        assertThat(SettlementRequestFingerprint.of(1L, CurrencyCode.BRL))
                .isEqualTo("bae7e88ecce9bbab651c28772fe397aafd91b899dfa02f1e2f811504e52ca24c");
        assertThat(SettlementRequestFingerprint.of(42L, CurrencyCode.USD))
                .isEqualTo("e647457b605bb53abad13de470c2ba005dcca8c67b44e59c7c4bc8baff16bf95");
    }

    @Test
    void differentCurrencyIsADifferentRequest() {
        assertThat(SettlementRequestFingerprint.of(1L, CurrencyCode.BRL))
                .isNotEqualTo(SettlementRequestFingerprint.of(1L, CurrencyCode.USD));
    }
}
