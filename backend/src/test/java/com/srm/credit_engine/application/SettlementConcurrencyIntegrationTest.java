package com.srm.credit_engine.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.srm.credit_engine.application.SettleReceivableUseCase.SettleCommand;
import com.srm.credit_engine.application.SettleReceivableUseCase.SettlementOutcome;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
import com.srm.credit_engine.support.GatedFxRateProvider;
import com.srm.credit_engine.support.IntegrationTestConfig;
import com.srm.credit_engine.support.MutableClock;
import com.srm.credit_engine.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Duas liquidações simultâneas do mesmo recebível (desafio §6, Sênior). A barreira no câmbio garante
 * que as duas leem a versão 0 do recebível antes de qualquer escrita: o conflito acontece sempre.
 */
class SettlementConcurrencyIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private SettleReceivableUseCase useCase;
    @Autowired
    private ReceivableJpaRepository receivableRepository;
    @Autowired
    private GatedFxRateProvider fxGate;
    @Autowired
    private MutableClock clock;
    @Autowired
    private JdbcClient jdbc;

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        clock.setInstant(IntegrationTestConfig.BASE_INSTANT);
        fxGate.registerRate("USD", "BRL", new BigDecimal("5.4321"),
                IntegrationTestConfig.BASE_INSTANT.minus(Duration.ofDays(2)));
        executor = Executors.newFixedThreadPool(2);
        fxGate.holdUntilConcurrentCallers(2);
    }

    @AfterEach
    void tearDown() {
        fxGate.release();
        executor.shutdownNow();
    }

    @Test
    void doubleClickWithSameKeyProducesOneSettlementAndBothCallersGetIt() throws Exception {
        ReceivableJpaEntity receivable = pendingReceivable();
        SettleCommand command = new SettleCommand(UUID.randomUUID().toString(), receivable.getId(), "USD");

        List<Outcome> outcomes = runConcurrently(command, command);

        assertThat(outcomes).allSatisfy(outcome -> assertThat(outcome.error()).isNull());
        assertThat(outcomes.get(0).result().settlement()).isEqualTo(outcomes.get(1).result().settlement());
        // um caller cria (201), o outro recebe o replay (200)
        assertThat(outcomes).filteredOn(outcome -> outcome.result().created()).hasSize(1);
        assertSingleSettlementAndVersion(receivable);
    }

    @Test
    void concurrentSettlementsWithDifferentKeysLetExactlyOneWin() throws Exception {
        ReceivableJpaEntity receivable = pendingReceivable();
        SettleCommand first = new SettleCommand(UUID.randomUUID().toString(), receivable.getId(), "USD");
        SettleCommand second = new SettleCommand(UUID.randomUUID().toString(), receivable.getId(), "USD");

        List<Outcome> outcomes = runConcurrently(first, second);

        assertThat(outcomes).filteredOn(outcome -> outcome.error() == null).hasSize(1);
        Throwable loserError = outcomes.stream()
                .map(Outcome::error)
                .filter(error -> error != null)
                .findFirst()
                .orElseThrow();
        assertThat(loserError)
                .isInstanceOf(ReceivableAlreadySettledException.class)
                .hasMessageContaining("already settled by a concurrent request")
                // prova de que quem barrou foi o @Version, e não a constraint UNIQUE
                .hasCauseInstanceOf(OptimisticLockingFailureException.class);
        assertSingleSettlementAndVersion(receivable);
    }

    private record Outcome(SettlementOutcome result, Throwable error) {
    }

    private List<Outcome> runConcurrently(SettleCommand a, SettleCommand b) throws InterruptedException {
        List<Future<SettlementOutcome>> futures = List.of(
                executor.submit(() -> useCase.execute(a)),
                executor.submit(() -> useCase.execute(b)));

        List<Outcome> outcomes = new ArrayList<>();
        for (Future<SettlementOutcome> future : futures) {
            try {
                outcomes.add(new Outcome(future.get(30, TimeUnit.SECONDS), null));
            } catch (ExecutionException e) {
                outcomes.add(new Outcome(null, e.getCause()));
            } catch (java.util.concurrent.TimeoutException e) {
                throw new AssertionError("Concurrent settlement did not finish in time", e);
            }
        }
        return outcomes;
    }

    private ReceivableJpaEntity pendingReceivable() {
        return receivableRepository.save(new ReceivableJpaEntity(
                "Cedente " + UUID.randomUUID(),
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                LocalDate.parse("2027-03-07")));
    }

    private void assertSingleSettlementAndVersion(ReceivableJpaEntity receivable) {
        long settlements = jdbc.sql("SELECT count(*) FROM settlements WHERE receivable_id = ?")
                .param(receivable.getId())
                .query(Long.class)
                .single();
        ReceivableJpaEntity reloaded = receivableRepository.findById(receivable.getId()).orElseThrow();

        assertThat(settlements).isEqualTo(1);
        assertThat(reloaded.getStatus()).isEqualTo(ReceivableStatus.SETTLED);
        // só uma das duas transações conseguiu o UPDATE condicionado à versão
        assertThat(reloaded.getVersion()).isEqualTo(1L);
    }
}
