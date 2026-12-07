package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceivableJpaRepository extends JpaRepository<ReceivableJpaEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ReceivableJpaEntity r WHERE r.id = :id")
    Optional<ReceivableJpaEntity> findByIdForUpdate(@Param("id") Long id);

    List<ReceivableJpaEntity> findByAssignorNameAndStatus(String assignorName, ReceivableStatus status);
}