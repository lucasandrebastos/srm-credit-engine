package com.srm.credit_engine.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.application.dto.SettleCommand;
import com.srm.credit_engine.application.dto.SettlementOutcome;
import com.srm.credit_engine.application.dto.SettlementResult;
import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.domain.exception.IdempotencyConflictException;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
import com.srm.credit_engine.support.IntegrationTestConfig;
import com.srm.credit_engine.support.MutableClock;
import com.srm.credit_engine.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Liquidação contra PostgreSQL real: transação, constraints e trigger só existem no banco,
 * então é aqui que atomicidade, idempotência e auditoria são provadas.
 */
class SettleReceivableUseCaseIntegrationTest extends PostgresIntegrationTest {

    /** Vencimentos relativos à data da operação do relógio de teste (2026-12-07). */
    private static final LocalDate DUE_IN_2_MONTHS = LocalDate.parse("2027-02-07");
    private static final LocalDate DUE_IN_3_MONTHS = LocalDate.parse("2027-03-07");

    /** Garante uma taxa "mais recente" distinta por teste, sem empate na ordenação. */
    private static final AtomicLong FX_SEQUENCE = new AtomicLong();

    @Autowired
    private SettleReceivableUseCase useCase;
    @Autowired
    private ReceivableJpaRepository receivableRepository;
    @Autowired
    private FxRateProvider fxRateProvider;
    @Autowired
    private MutableClock clock;
    @Autowired
    private JdbcClient jdbc;

    private Long currentFxRateId;

    @BeforeEach
    void setUp() {
        clock.setInstant(IntegrationTestConfig.BASE_INSTANT);
        currentFxRateId = fxRateProvider.registerRate(
                "USD",
                "BRL",
                new BigDecimal("5.4321"),
                IntegrationTestConfig.BASE_INSTANT.minus(Duration.ofDays(1))
                        .plusMillis(FX_SEQUENCE.incrementAndGet()))
                .getId();
    }

    @Test
    void shouldSettleGoldenCaseC1InBrlAndPersistAuditTrail() {
        ReceivableJpaEntity receivable = pending(ReceivableType.DUPLICATA_MERCANTIL, "100000.00", DUE_IN_3_MONTHS);

        SettlementResult result = useCase.execute(new SettleCommand(newKey(), receivable.getId(), "BRL")).settlement();

        assertThat(result.termMonths()).isEqualTo(3);
        assertThat(result.presentValueBrl()).isEqualTo(new BigDecimal("92859.94"));
        assertThat(result.discountAmountBrl()).isEqualTo(new BigDecimal("7140.06"));
        assertThat(result.settledAmount()).isEqualTo(new BigDecimal("92859.94"));
        assertThat(result.fxRateId()).isNull();
        assertThat(result.fxRateUsed()).isEqualTo(new BigDecimal("1.000000"));
        assertThat(result.settledAt()).isEqualTo(IntegrationTestConfig.BASE_INSTANT);
        assertThat(statusOf(receivable)).isEqualTo(ReceivableStatus.SETTLED);
        assertThat(settlementCount(receivable)).isEqualTo(1);
    }

    @Test
    void shouldSettleGoldenCaseC3InUsdRecordingTheFxRateUsed() {
        ReceivableJpaEntity receivable = pending(ReceivableType.DUPLICATA_MERCANTIL, "100000.00", DUE_IN_3_MONTHS);

        SettlementResult result = useCase.execute(new SettleCommand(newKey(), receivable.getId(), "USD")).settlement();

        assertThat(result.paymentCurrency()).isEqualTo("USD");
        assertThat(result.fxRateId()).isEqualTo(currentFxRateId);
        assertThat(result.fxRateUsed()).isEqualTo(new BigDecimal("5.432100"));
        assertThat(result.presentValueBrl()).isEqualTo(new BigDecimal("92859.94"));
        assertThat(result.settledAmount()).isEqualTo(new BigDecimal("17094.67"));
    }

    @Test
    void shouldAuditTheRealSpreadOfTheReceivableType() {
        ReceivableJpaEntity receivable = pending(ReceivableType.CHEQUE_PRE_DATADO, "25000.00", DUE_IN_2_MONTHS);

        SettlementResult result = useCase.execute(new SettleCommand(newKey(), receivable.getId(), "BRL")).settlement();

        assertThat(result.baseRate()).isEqualTo(new BigDecimal("0.010000"));
        assertThat(result.spreadRate()).isEqualTo(new BigDecimal("0.025000"));
        assertThat(result.settledAmount()).isEqualTo(new BigDecimal("23337.77"));
    }

    @Test
    void shouldReplayOriginalSettlementWhenRetryArrivesLater() {
        ReceivableJpaEntity receivable = pending(ReceivableType.DUPLICATA_MERCANTIL, "100000.00", DUE_IN_3_MONTHS);
        SettleCommand command = new SettleCommand(newKey(), receivable.getId(), "USD");

        SettlementOutcome first = useCase.execute(command);
        clock.advance(Duration.ofSeconds(30)); // retry de rede chega depois
        SettlementOutcome retry = useCase.execute(command);

        assertThat(first.created()).isTrue();
        assertThat(retry.created()).isFalse();
        assertThat(retry.settlement()).isEqualTo(first.settlement());
        assertThat(settlementCount(receivable)).isEqualTo(1);
    }

    @Test
    void shouldRejectSameKeyWithDifferentPayload() {
        ReceivableJpaEntity receivable = pending(ReceivableType.DUPLICATA_MERCANTIL, "50000.00", DUE_IN_2_MONTHS);
        String key = newKey();
        useCase.execute(new SettleCommand(key, receivable.getId(), "BRL"));

        assertThatThrownBy(() -> useCase.execute(new SettleCommand(key, receivable.getId(), "USD")))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining("different request parameters");
        assertThat(settlementCount(receivable)).isEqualTo(1);
    }

    @Test
    void shouldRejectAlreadySettledReceivableWithNewKey() {
        ReceivableJpaEntity receivable = pending(ReceivableType.CHEQUE_PRE_DATADO, "25000.00", DUE_IN_2_MONTHS);
        useCase.execute(new SettleCommand(newKey(), receivable.getId(), "BRL"));

        assertThatThrownBy(() -> useCase.execute(new SettleCommand(newKey(), receivable.getId(), "BRL")))
                .isInstanceOf(ReceivableAlreadySettledException.class)
                .hasMessageContaining("already settled");
        assertThat(settlementCount(receivable)).isEqualTo(1);
    }

    @Test
    void shouldRejectOverdueReceivableWithoutChangingIt() {
        ReceivableJpaEntity receivable = pending(
                ReceivableType.DUPLICATA_MERCANTIL, "10000.00", LocalDate.parse("2026-12-07"));

        assertThatThrownBy(() -> useCase.execute(new SettleCommand(newKey(), receivable.getId(), "BRL")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(statusOf(receivable)).isEqualTo(ReceivableStatus.PENDING);
        assertThat(settlementCount(receivable)).isZero();
    }

    @Test
    void shouldRejectUnknownReceivable() {
        assertThatThrownBy(() -> useCase.execute(new SettleCommand(newKey(), Long.MAX_VALUE, "BRL")))
                .isInstanceOf(ReceivableNotFoundException.class);
    }

    private ReceivableJpaEntity pending(ReceivableType type, String faceValue, LocalDate dueDate) {
        return receivableRepository.save(new ReceivableJpaEntity(
                "Cedente " + UUID.randomUUID(), type, new BigDecimal(faceValue), dueDate));
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private ReceivableStatus statusOf(ReceivableJpaEntity receivable) {
        return receivableRepository.findById(receivable.getId()).orElseThrow().getStatus();
    }

    private long settlementCount(ReceivableJpaEntity receivable) {
        return jdbc.sql("SELECT count(*) FROM settlements WHERE receivable_id = ?")
                .param(receivable.getId())
                .query(Long.class)
                .single();
    }
}
