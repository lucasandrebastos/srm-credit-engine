package com.srm.credit_engine.infrastructure.fx;

import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.infrastructure.persistence.FxRateJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.FxRateJpaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cadastro de taxas no banco (fonte de verdade da precificação). Acesso direto, na transação de
 * quem chama: timeout e retry ficam na integração externa ({@code FxRateRefresher}), não aqui.
 */
@Component
public class LocalFxRateProvider implements FxRateProvider {

    private final FxRateJpaRepository repository;
    private final Clock clock;

    public LocalFxRateProvider(FxRateJpaRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public FxRate registerRate(
            String baseCurrency, String quoteCurrency, BigDecimal rate, Instant validFrom) {
        Instant now = clock.instant();
        FxRate domainRate = new FxRate(
                null, baseCurrency, quoteCurrency, rate, validFrom != null ? validFrom : now, now);
        return repository.save(FxRateJpaEntity.fromDomain(domainRate)).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public FxRate getLatestRate(String baseCurrency, String quoteCurrency, Instant asOf) {
        // Normaliza e valida os códigos pelo mesmo construtor do domínio usado no cadastro.
        FxRate probe = new FxRate(null, baseCurrency, quoteCurrency, BigDecimal.ONE, Instant.EPOCH, Instant.EPOCH);
        Instant referenceTime = asOf != null ? asOf : clock.instant();

        return repository.findLatestValidRate(probe.getBaseCurrency(), probe.getQuoteCurrency(), referenceTime)
                .map(FxRateJpaEntity::toDomain)
                .orElseThrow(() -> new NoSuchElementException(
                        "No FX rate found for %s/%s valid at or before %s"
                                .formatted(probe.getBaseCurrency(), probe.getQuoteCurrency(), referenceTime)));
    }
}
