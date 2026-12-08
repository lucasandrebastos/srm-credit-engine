package com.srm.credit_engine.domain.pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TermCalculatorTest {

    private static Instant noonInSaoPaulo(String date) {
        return LocalDate.parse(date).atTime(12, 0).atZone(TermCalculator.BUSINESS_ZONE).toInstant();
    }

    @ParameterizedTest(name = "{0} -> {1} = {2} meses")
    @CsvSource({
            "2026-03-15, 2026-04-15, 1",
            "2026-03-15, 2026-06-15, 3",
            "2026-03-15, 2026-03-16, 1",
            "2026-03-15, 2026-04-16, 2",
            "2026-03-01, 2026-04-15, 2",
            "2026-01-31, 2026-02-28, 1",
            "2026-01-31, 2026-03-01, 2",
            "2028-01-31, 2028-02-29, 1",
            "2026-12-07, 2027-03-07, 3"
    })
    void shouldCountCalendarMonthsRoundingPartialMonthUp(String operationDate, String dueDate, int expected) {
        int term = TermCalculator.termInMonths(noonInSaoPaulo(operationDate), LocalDate.parse(dueDate));

        assertEquals(expected, term);
    }

    @Test
    void shouldUseSaoPauloDateNotUtcDate() {
        Instant lateEveningInSaoPaulo = Instant.parse("2026-12-08T01:30:00Z");

        int term = TermCalculator.termInMonths(lateEveningInSaoPaulo, LocalDate.parse("2026-12-08"));

        assertEquals(1, term);
    }

    @Test
    void shouldRejectDueDateOnTheOperationDate() {
        Instant now = noonInSaoPaulo("2026-12-07");

        assertThrows(IllegalArgumentException.class,
                () -> TermCalculator.termInMonths(now, LocalDate.parse("2026-12-07")));
    }

    @Test
    void shouldRejectDueDateInThePast() {
        Instant now = noonInSaoPaulo("2026-12-07");

        assertThrows(IllegalArgumentException.class,
                () -> TermCalculator.termInMonths(now, LocalDate.parse("2026-11-30")));
    }

    @Test
    void shouldRejectMissingDueDate() {
        Instant now = noonInSaoPaulo("2026-12-07");

        assertThrows(IllegalArgumentException.class, () -> TermCalculator.termInMonths(now, null));
    }
}
