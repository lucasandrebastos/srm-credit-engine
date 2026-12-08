package com.srm.credit_engine.application.usecase;

import com.srm.credit_engine.application.dto.SettlementResult;
import com.srm.credit_engine.application.port.out.SettlementRepository;
import java.util.NoSuchElementException;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consulta de uma liquidação registrada (liquidações são imutáveis). */
@Service
public class GetSettlementUseCase {

    private final SettlementRepository repository;

    public GetSettlementUseCase(SettlementRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    @Transactional(readOnly = true)
    public SettlementResult execute(Long id) {
        return repository.findById(id)
                .map(SettlementResult::from)
                .orElseThrow(() -> new NoSuchElementException("Settlement not found: " + id));
    }
}
