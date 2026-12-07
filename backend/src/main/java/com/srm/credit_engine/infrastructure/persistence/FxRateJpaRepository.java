package com.srm.credit_engine.infrastructure.persistence;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FxRateJpaRepository extends JpaRepository<FxRateJpaEntity, Long> {

    @Query("""
            SELECT f FROM FxRateJpaEntity f
            WHERE f.baseCurrency = :baseCurrency
              AND f.quoteCurrency = :quoteCurrency
              AND f.validFrom <= :referenceTime
            ORDER BY f.validFrom DESC, f.createdAt DESC
            LIMIT 1
            """)
    Optional<FxRateJpaEntity> findLatestValidRate(
            @Param("baseCurrency") String baseCurrency,
            @Param("quoteCurrency") String quoteCurrency,
            @Param("referenceTime") Instant referenceTime);
}