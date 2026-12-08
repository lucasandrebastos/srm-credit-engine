package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.domain.model.ReceivableStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceivableJpaRepository extends JpaRepository<ReceivableJpaEntity, Long> {

    List<ReceivableJpaEntity> findByAssignorNameAndStatus(String assignorName, ReceivableStatus status);
}
