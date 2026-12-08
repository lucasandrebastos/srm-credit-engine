package com.srm.credit_engine.application.port.out;

import com.srm.credit_engine.domain.model.Receivable;
import java.util.Optional;

/** Porta de persistência de recebíveis. */
public interface ReceivableRepository {

    /** Grava um recebível novo e o devolve com id, versão e data de criação. */
    Receivable add(Receivable receivable);

    Optional<Receivable> findById(Long id);

    /**
     * Grava imediatamente (não no commit) a mudança de estado de um recebível já persistido.
     * A gravação é condicionada à versão lida: se outra transação alterou o recebível nesse meio
     * tempo, lança {@link org.springframework.dao.OptimisticLockingFailureException}.
     */
    void update(Receivable receivable);
}
