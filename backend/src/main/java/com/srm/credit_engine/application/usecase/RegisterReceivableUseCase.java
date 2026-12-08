package com.srm.credit_engine.application.usecase;

import com.srm.credit_engine.application.dto.ReceivableResult;
import com.srm.credit_engine.application.dto.RegisterReceivableCommand;
import com.srm.credit_engine.application.port.out.ReceivableRepository;
import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.pricing.TermCalculator;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cadastro de recebíveis cedidos ao fundo (valor de face sempre em BRL). */
@Service
public class RegisterReceivableUseCase {

    private final ReceivableRepository repository;
    private final Clock clock;

    public RegisterReceivableUseCase(ReceivableRepository repository, Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public ReceivableResult execute(RegisterReceivableCommand command) {
        Objects.requireNonNull(command, "command is required");
        Receivable receivable = Receivable.register(
                command.assignorName(), command.type(), command.faceValue(), command.dueDate());
        // Mesma regra de prazo da precificação: um título vencido não pode ser cedido.
        TermCalculator.termInMonths(Instant.now(clock), receivable.getDueDate());

        return ReceivableResult.from(repository.add(receivable));
    }
}
