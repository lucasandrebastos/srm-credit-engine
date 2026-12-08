package com.srm.credit_engine.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class IdempotencyKeyTest {

    @Test
    void keyIsTrimmed() {
        assertThat(new IdempotencyKey("  abc-123  ").value()).isEqualTo("abc-123");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void keyIsRequired(String raw) {
        assertThatThrownBy(() -> new IdempotencyKey(raw))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("idempotencyKey is required");
    }

    @Test
    void keyFitsTheColumnLimitAfterTrimming() {
        String atLimit = "k".repeat(IdempotencyKey.MAX_LENGTH);

        assertThat(new IdempotencyKey(" " + atLimit + " ").value()).hasSize(IdempotencyKey.MAX_LENGTH);
        assertThatThrownBy(() -> new IdempotencyKey(atLimit + "k"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("idempotencyKey must have at most 128 characters");
    }
}
