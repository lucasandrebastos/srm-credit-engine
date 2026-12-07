package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.infrastructure.persistence.SettlementJpaEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementJpaRepository extends JpaRepository<SettlementJpaEntity, Long> {

    Optional<SettlementJpaEntity> findByReceivableId(Long receivableId);

    Optional<SettlementJpaEntity> findByIdempotencyKey(String idempotencyKey);
}