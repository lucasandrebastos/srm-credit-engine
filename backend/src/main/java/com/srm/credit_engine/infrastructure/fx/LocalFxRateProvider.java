package com.srm.credit_engine.infrastructure.fx;

import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.infrastructure.persistence.FxRateJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.FxRateJpaRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LocalFxRateProvider implements FxRateProvider {

    private static final int MAX_RETRIES = 2;
    private static final long TIMEOUT_MS = 1500;

    private final FxRateJpaRepository repository;

    public LocalFxRateProvider(FxRateJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public FxRate registerRate(
            String baseCurrency, String quoteCurrency, BigDecimal rate, Instant validFrom) {
        Instant effectiveValidFrom = validFrom != null ? validFrom : Instant.now();
        FxRate domainRate = new FxRate(
                null, baseCurrency, quoteCurrency, rate, effectiveValidFrom, Instant.now());

        FxRateJpaEntity saved = executeWithTimeoutAndRetry(() ->
                repository.save(FxRateJpaEntity.fromDomain(domainRate)));
        return saved.toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public FxRate getLatestRate(String baseCurrency, String quoteCurrency, Instant asOf) {
        FxRate probe = new FxRate(
                null, baseCurrency, quoteCurrency, BigDecimal.ONE, Instant.now(), Instant.now());
        Instant referenceTime = asOf != null ? asOf : Instant.now();

        FxRateJpaEntity found = executeWithTimeoutAndRetry(() ->
                repository.findLatestValidRate(
                        probe.getBaseCurrency(), probe.getQuoteCurrency(), referenceTime))
                .orElseThrow(() -> new NoSuchElementException(
                        "No FX rate found for %s/%s valid at or before %s"
                                .formatted(probe.getBaseCurrency(), probe.getQuoteCurrency(), referenceTime)));

        return found.toDomain();
    }

    private <T> T executeWithTimeoutAndRetry(Callable<T> action) {
        RuntimeException lastError = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                return CompletableFuture.supplyAsync(() -> {
                            try {
                                return action.call();
                            } catch (RuntimeException ex) {
                                throw ex;
                            } catch (Exception ex) {
                                throw new IllegalStateException("FX provider execution failed", ex);
                            }
                        })
                        .orTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .join();
            } catch (CompletionException ex) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                if (cause instanceof IllegalArgumentException iae) {
                    throw iae;
                }
                if (cause instanceof NoSuchElementException nsee) {
                    throw nsee;
                }
                lastError = new IllegalStateException(
                        "FX lookup failed on attempt " + (attempt + 1), cause);
            }
        }
        throw lastError;
    }
}