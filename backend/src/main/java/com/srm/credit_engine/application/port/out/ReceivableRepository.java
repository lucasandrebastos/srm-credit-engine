package com.srm.credit_engine.application.port.out;

import com.srm.credit_engine.domain.model.Receivable;
import java.util.Optional;

public interface ReceivableRepository {

    Receivable add(Receivable receivable);

    Optional<Receivable> findById(Long id);

    void update(Receivable receivable);
}
