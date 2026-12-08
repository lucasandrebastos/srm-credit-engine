package com.srm.credit_engine.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ReceivableTest {

    private static final LocalDate DUE_DATE = LocalDate.parse("2027-03-07");

    @Test
    void registeredReceivableIsPendingAndNotYetPersisted() {
        Receivable receivable = Receivable.register(
                "  Cedente SA  ", ReceivableType.DUPLICATA_MERCANTIL, new BigDecimal("1000.00"), DUE_DATE);

        assertThat(receivable.getStatus()).isEqualTo(ReceivableStatus.PENDING);
        assertThat(receivable.getAssignorName()).isEqualTo("Cedente SA");
        assertThat(receivable.getId()).isNull();
        assertThat(receivable.getVersion()).isNull();
    }

    @Test
    void registerRejectsBlankAssignor() {
        assertThatThrownBy(() -> Receivable.register(
                " ", ReceivableType.DUPLICATA_MERCANTIL, BigDecimal.TEN, DUE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("assignorName is required");
    }

    @Test
    void registerRejectsMissingType() {
        assertThatThrownBy(() -> Receivable.register("Cedente", null, BigDecimal.TEN, DUE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("type is required");
    }

    @Test
    void registerRejectsNonPositiveFaceValue() {
        assertThatThrownBy(() -> Receivable.register(
                "Cedente", ReceivableType.CHEQUE_PRE_DATADO, BigDecimal.ZERO, DUE_DATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("faceValue must be greater than zero");
    }

    @Test
    void settlingAPendingReceivableMarksItSettled() {
        Receivable receivable = persisted(ReceivableStatus.PENDING);

        receivable.settle();

        assertThat(receivable.getStatus()).isEqualTo(ReceivableStatus.SETTLED);
    }

    @Test
    void aReceivableCannotBeSettledTwice() {
        Receivable receivable = persisted(ReceivableStatus.SETTLED);

        assertThatThrownBy(receivable::settle).isInstanceOf(ReceivableAlreadySettledException.class);
        assertThat(receivable.getStatus()).isEqualTo(ReceivableStatus.SETTLED);
    }

    private static Receivable persisted(ReceivableStatus status) {
        return Receivable.restore(
                42L, "Cedente", ReceivableType.DUPLICATA_MERCANTIL, new BigDecimal("1000.00"),
                DUE_DATE, status, 0L, Instant.parse("2026-12-01T12:00:00Z"));
    }
}
