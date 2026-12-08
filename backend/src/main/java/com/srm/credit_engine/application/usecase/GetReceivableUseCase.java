package com.srm.credit_engine.application.usecase;

import com.srm.credit_engine.application.dto.ReceivableResult;
import com.srm.credit_engine.application.port.out.ReceivableRepository;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GetReceivableUseCase {

    private final ReceivableRepository repository;

    public GetReceivableUseCase(ReceivableRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    @Transactional(readOnly = true)
    public ReceivableResult execute(Long id) {
        return repository.findById(id)
                .map(ReceivableResult::from)
                .orElseThrow(() -> new ReceivableNotFoundException(id));
    }
}
