package com.srm.credit_engine.application;

import com.srm.credit_engine.application.port.out.ReceivableRepository;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.domain.pricing.TermCalculator;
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

    private final ReceivableRepository repository;
    private final Clock clock;

    public ReceivableService(ReceivableRepository repository, Clock clock) {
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

        static ReceivableResult from(Receivable receivable) {
            return new ReceivableResult(
                    receivable.getId(),
                    receivable.getAssignorName(),
                    receivable.getType(),
                    receivable.getFaceValueBrl(),
                    receivable.getDueDate(),
                    receivable.getStatus(),
                    receivable.getCreatedAt());
        }
    }

    @Transactional
    public ReceivableResult register(RegisterReceivableCommand command) {
        Objects.requireNonNull(command, "command is required");
        Receivable receivable = Receivable.register(
                command.assignorName(), command.type(), command.faceValue(), command.dueDate());
        // Mesma regra de prazo da precificação: um título vencido não pode ser cedido.
        TermCalculator.termInMonths(Instant.now(clock), receivable.getDueDate());

        return ReceivableResult.from(repository.add(receivable));
    }

    @Transactional(readOnly = true)
    public ReceivableResult get(Long id) {
        return repository.findById(id)
                .map(ReceivableResult::from)
                .orElseThrow(() -> new ReceivableNotFoundException(id));
    }
}
