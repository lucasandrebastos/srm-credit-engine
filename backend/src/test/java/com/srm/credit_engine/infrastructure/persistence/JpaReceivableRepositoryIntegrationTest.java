package com.srm.credit_engine.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.application.port.out.ReceivableRepository;
import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;

/** O adaptador da porta preserva o controle de versão que protege a liquidação concorrente. */
class JpaReceivableRepositoryIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private ReceivableRepository repository;

    @Test
    void addAssignsIdentityVersionAndCreationTime() {
        Receivable saved = repository.add(newReceivable());

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getVersion()).isZero();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(repository.findById(saved.getId())).get()
                .extracting(Receivable::getStatus).isEqualTo(ReceivableStatus.PENDING);
    }

    @Test
    void updatePersistsTheNewStatusAndBumpsTheVersion() {
        Long id = repository.add(newReceivable()).getId();
        Receivable current = repository.findById(id).orElseThrow();

        current.settle();
        repository.update(current);

        Receivable reloaded = repository.findById(id).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(ReceivableStatus.SETTLED);
        assertThat(reloaded.getVersion()).isEqualTo(1L);
    }

    @Test
    void updateWithAStaleVersionIsRejected() {
        Long id = repository.add(newReceivable()).getId();
        Receivable first = repository.findById(id).orElseThrow();
        Receivable stale = repository.findById(id).orElseThrow();

        first.settle();
        repository.update(first);
        stale.settle();

        assertThatThrownBy(() -> repository.update(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(repository.findById(id).orElseThrow().getVersion()).isEqualTo(1L);
    }

    private static Receivable newReceivable() {
        return Receivable.register(
                "Cedente " + UUID.randomUUID(),
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("1000.00"),
                LocalDate.parse("2027-03-07"));
    }
}
