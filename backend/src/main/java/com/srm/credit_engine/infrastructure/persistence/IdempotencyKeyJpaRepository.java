package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.infrastructure.persistence.IdempotencyKeyJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyKeyJpaRepository extends JpaRepository<IdempotencyKeyJpaEntity, String> {
}