package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.application.port.out.SettlementRepository;
import com.srm.credit_engine.domain.model.Settlement;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * Adaptador JPA da porta {@link SettlementRepository}. Com id IDENTITY o INSERT sai no próprio
 * {@code add}: violação de UNIQUE (chave ou recebível) chega ao chamador como
 * DataIntegrityViolationException, ainda dentro da transação.
 */
@Repository
class JpaSettlementRepository implements SettlementRepository {

    private final SettlementJpaRepository jpa;

    JpaSettlementRepository(SettlementJpaRepository jpa) {
        this.jpa = Objects.requireNonNull(jpa);
    }

    @Override
    public Settlement add(Settlement settlement) {
        return jpa.save(SettlementJpaEntity.fromNew(settlement)).toDomain();
    }

    @Override
    public Optional<Settlement> findById(Long id) {
        return jpa.findById(id).map(SettlementJpaEntity::toDomain);
    }

    @Override
    public Optional<Settlement> findByIdempotencyKey(String idempotencyKey) {
        return jpa.findByIdempotencyKey(idempotencyKey).map(SettlementJpaEntity::toDomain);
    }

    @Override
    public Optional<Settlement> findByReceivableId(Long receivableId) {
        return jpa.findByReceivableId(receivableId).map(SettlementJpaEntity::toDomain);
    }
}
