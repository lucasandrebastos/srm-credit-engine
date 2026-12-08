package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.application.port.out.ReceivableRepository;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.model.Receivable;
import java.util.Objects;
import java.util.Optional;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

@Repository
class JpaReceivableRepository implements ReceivableRepository {

    private final ReceivableJpaRepository jpa;

    JpaReceivableRepository(ReceivableJpaRepository jpa) {
        this.jpa = Objects.requireNonNull(jpa);
    }

    @Override
    public Receivable add(Receivable receivable) {
        return jpa.save(ReceivableJpaEntity.fromNew(receivable)).toDomain();
    }

    @Override
    public Optional<Receivable> findById(Long id) {
        return jpa.findById(id).map(ReceivableJpaEntity::toDomain);
    }

    @Override
    public void update(Receivable receivable) {
        ReceivableJpaEntity entity = jpa.findById(receivable.getId())
                .orElseThrow(() -> new ReceivableNotFoundException(receivable.getId()));
        if (!Objects.equals(entity.getVersion(), receivable.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(ReceivableJpaEntity.class, receivable.getId());
        }
        entity.updateStatus(receivable.getStatus());
        jpa.saveAndFlush(entity);
    }
}
