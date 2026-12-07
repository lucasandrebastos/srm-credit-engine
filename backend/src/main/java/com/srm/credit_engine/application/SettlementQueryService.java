package com.srm.credit_engine.application;

import com.srm.credit_engine.infrastructure.persistence.SettlementJpaRepository;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leitura de liquidações registradas (somente consulta; liquidações são imutáveis). */
@Service
public class SettlementQueryService {

    private final SettlementJpaRepository repository;

    public SettlementQueryService(SettlementJpaRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    @Transactional(readOnly = true)
    public SettlementResult get(Long id) {
        return repository.findById(id)
                .map(SettlementResult::from)
                .orElseThrow(() -> new NoSuchElementException("Settlement not found: " + id));
    }
}
