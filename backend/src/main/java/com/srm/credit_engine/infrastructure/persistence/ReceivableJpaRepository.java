package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.domain.model.ReceivableStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Sem lock pessimista: a concorrência na liquidação é controlada por optimistic locking
 * ({@code @Version} em {@link ReceivableJpaEntity}).
 */
public interface ReceivableJpaRepository extends JpaRepository<ReceivableJpaEntity, Long> {

    List<ReceivableJpaEntity> findByAssignorNameAndStatus(String assignorName, ReceivableStatus status);
}
