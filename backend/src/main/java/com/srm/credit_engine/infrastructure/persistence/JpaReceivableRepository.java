package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.application.port.out.ReceivableRepository;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.model.Receivable;
import java.util.Objects;
import java.util.Optional;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

/** Adaptador JPA da porta {@link ReceivableRepository}. */
@Repository
class JpaReceivableRepository implements ReceivableRepository {

    private final ReceivableJpaRepository jpa;

    JpaReceivableRepository(ReceivableJpaRepository jpa) {
        this.jpa = Objects.requireNonNull(jpa);
    }

    @Override
    public Receivable add(Receivable receivable) {
        return jpa.save(ReceivableJpaEntity.fromNew(receivable)).toDomain();
    }

    @Override
    public Optional<Receivable> findById(Long id) {
        return jpa.findById(id).map(ReceivableJpaEntity::toDomain);
    }

    /**
     * Na mesma transação da leitura, findById devolve a entidade já gerenciada (sem nova consulta).
     * Duas barreiras garantem a regra de versão:
     * <ol>
     *   <li>a versão do domínio é comparada à da entidade, para o caso de o recebível ter sido lido
     *       em outra transação;</li>
     *   <li>o flush emite {@code UPDATE ... WHERE version = ?}: a requisição concorrente perdedora
     *       espera o commit da vencedora, afeta 0 linhas e recebe OptimisticLockingFailure.</li>
     * </ol>
     */
    @Override
    public void update(Receivable receivable) {
        ReceivableJpaEntity entity = jpa.findById(receivable.getId())
                .orElseThrow(() -> new ReceivableNotFoundException(receivable.getId()));
        if (!Objects.equals(entity.getVersion(), receivable.getVersion())) {
            throw new ObjectOptimisticLockingFailureException(ReceivableJpaEntity.class, receivable.getId());
        }
        entity.updateStatus(receivable.getStatus());
        jpa.saveAndFlush(entity);
    }
}
