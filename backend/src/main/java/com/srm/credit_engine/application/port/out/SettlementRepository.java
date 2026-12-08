package com.srm.credit_engine.application.port.out;

import com.srm.credit_engine.domain.model.Settlement;
import java.util.Optional;

public interface SettlementRepository {

    Settlement add(Settlement settlement);

    Optional<Settlement> findById(Long id);

    Optional<Settlement> findByIdempotencyKey(String idempotencyKey);

    Optional<Settlement> findByReceivableId(Long receivableId);
}
