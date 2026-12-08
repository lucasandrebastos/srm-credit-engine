package com.srm.credit_engine.application.port.out;

import com.srm.credit_engine.domain.model.Settlement;
import java.util.Optional;

/**
 * Porta de persistência de liquidações (append-only: não há atualização nem exclusão).
 * Chave de idempotência e recebível são únicos: gravar uma segunda liquidação para qualquer um
 * deles lança {@link org.springframework.dao.DataIntegrityViolationException}.
 */
public interface SettlementRepository {

    /** Grava a liquidação e a devolve com o id atribuído. */
    Settlement add(Settlement settlement);

    Optional<Settlement> findById(Long id);

    Optional<Settlement> findByIdempotencyKey(String idempotencyKey);

    Optional<Settlement> findByReceivableId(Long receivableId);
}
