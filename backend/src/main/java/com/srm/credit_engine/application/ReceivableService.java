package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.domain.pricing.TermCalculator;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cadastro e consulta de recebíveis cedidos ao fundo (valor de face sempre em BRL). */
@Service
public class ReceivableService {

    private final ReceivableJpaRepository repository;
    private final Clock clock;

    public ReceivableService(ReceivableJpaRepository repository, Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
    }

    public record RegisterReceivableCommand(
            String assignorName,
            ReceivableType type,
            BigDecimal faceValue,
            LocalDate dueDate) {
    }

    public record ReceivableResult(
            Long id,
            String assignorName,
            ReceivableType type,
            BigDecimal faceValue,
            LocalDate dueDate,
            ReceivableStatus status,
            Instant createdAt) {

        static ReceivableResult from(ReceivableJpaEntity entity) {
            return new ReceivableResult(
                    entity.getId(),
                    entity.getAssignorName(),
                    entity.getReceivableType(),
                    entity.getFaceValue(),
                    entity.getDueDate(),
                    entity.getStatus(),
                    entity.getCreatedAt());
        }
    }

    @Transactional
    public ReceivableResult register(RegisterReceivableCommand command) {
        Objects.requireNonNull(command, "command is required");
        if (command.assignorName() == null || command.assignorName().isBlank()) {
            throw new IllegalArgumentException("assignorName is required");
        }
        if (command.type() == null) {
            throw new IllegalArgumentException("type is required");
        }
        if (command.faceValue() == null || command.faceValue().signum() <= 0) {
            throw new IllegalArgumentException("faceValue must be greater than zero");
        }
        // Mesma regra de prazo da precificação: um título vencido não pode ser cedido.
        TermCalculator.termInMonths(Instant.now(clock), command.dueDate());

        ReceivableJpaEntity saved = repository.save(new ReceivableJpaEntity(
                command.assignorName().trim(),
                command.type(),
                command.faceValue(),
                command.dueDate()));
        return ReceivableResult.from(saved);
    }

    @Transactional(readOnly = true)
    public ReceivableResult get(Long id) {
        return repository.findById(id)
                .map(ReceivableResult::from)
                .orElseThrow(() -> new ReceivableNotFoundException(id));
    }
}
