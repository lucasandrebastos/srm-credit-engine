package com.srm.credit_engine.support;

import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Delega ao provedor real e, quando armado, segura cada chamada de câmbio até que N threads
 * cheguem. Na liquidação em USD a consulta de câmbio fica entre a leitura do recebível e a escrita:
 * assim todas as threads leem a mesma versão antes de qualquer uma escrever, e o conflito é
 * determinístico (sem sleep, sem depender de sorte no escalonamento).
 */
public class GatedFxRateProvider implements FxRateProvider {

    private static final long MAX_WAIT_SECONDS = 10;

    private final FxRateProvider delegate;
    private volatile CyclicBarrier barrier;

    public GatedFxRateProvider(FxRateProvider delegate) {
        this.delegate = delegate;
    }

    public void holdUntilConcurrentCallers(int parties) {
        this.barrier = new CyclicBarrier(parties);
    }

    public void release() {
        this.barrier = null;
    }

    @Override
    public FxRate registerRate(String baseCurrency, String quoteCurrency, BigDecimal rate, Instant validFrom) {
        return delegate.registerRate(baseCurrency, quoteCurrency, rate, validFrom);
    }

    @Override
    public FxRate getLatestRate(String baseCurrency, String quoteCurrency, Instant asOf) {
        FxRate rate = delegate.getLatestRate(baseCurrency, quoteCurrency, asOf);
        CyclicBarrier current = barrier;
        if (current != null) {
            try {
                current.await(MAX_WAIT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for concurrent callers", e);
            } catch (BrokenBarrierException | TimeoutException e) {
                throw new IllegalStateException("Concurrent callers did not meet at the FX gate", e);
            }
        }
        return rate;
    }
}
