package com.srm.credit_engine.application.service;

import com.srm.credit_engine.application.port.out.FxQuote;
import com.srm.credit_engine.application.port.out.FxQuoteClient;
import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.domain.exception.FxProviderUnavailableException;
import com.srm.credit_engine.domain.model.FxRate;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Busca a cotação no provedor externo e a registra como nova taxa vigente.
 *
 * <p>Timeout e retry valem só para a <b>leitura</b> da cotação (idempotente). A gravação acontece
 * uma única vez, depois do loop: repetir um INSERT após timeout poderia duplicar a taxa.
 * Nenhuma transação nem conexão de banco fica aberta durante a chamada remota.
 *
 * <p>A liquidação não chama este serviço: ela lê a taxa já persistida. Se o provedor cair, o que
 * falha é o refresh (503); liquidações em andamento não são afetadas.
 */
@Service
public class FxRateRefresher {

    private static final Logger log = LoggerFactory.getLogger(FxRateRefresher.class);
    private static final String BASE = "USD";
    private static final String QUOTE = "BRL";

    private final FxQuoteClient quoteClient;
    private final FxRateProvider rateProvider;
    private final Clock clock;
    private final Duration timeout;
    private final int maxAttempts;
    private final Duration backoff;
    private final MeterRegistry meterRegistry;
    // Thread virtual por chamada: future.cancel(true) interrompe a chamada que estourou o timeout
    // sem prender threads de plataforma de um pool compartilhado.
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public FxRateRefresher(
            FxQuoteClient quoteClient,
            FxRateProvider rateProvider,
            Clock clock,
            @Value("${app.fx.provider.timeout}") Duration timeout,
            @Value("${app.fx.provider.max-attempts}") int maxAttempts,
            @Value("${app.fx.provider.backoff}") Duration backoff,
            MeterRegistry meterRegistry) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("max-attempts must be at least 1");
        }
        this.meterRegistry = Objects.requireNonNull(meterRegistry);
        this.quoteClient = Objects.requireNonNull(quoteClient);
        this.rateProvider = Objects.requireNonNull(rateProvider);
        this.clock = Objects.requireNonNull(clock);
        this.timeout = Objects.requireNonNull(timeout);
        this.maxAttempts = maxAttempts;
        this.backoff = Objects.requireNonNull(backoff);
    }

    public FxRate refreshUsdBrl() {
        String result = "failure";
        try {
            FxQuote quote = fetchWithRetry();
            if (quote == null || quote.rate() == null || quote.rate().compareTo(BigDecimal.ZERO) <= 0) {
                // Resposta inválida não é falha transitória: não adianta repetir.
                throw new FxProviderUnavailableException("FX provider returned an invalid quote", null);
            }
            Instant validFrom = quote.quotedAt() != null ? quote.quotedAt() : clock.instant();
            FxRate saved = rateProvider.registerRate(BASE, QUOTE, quote.rate(), validFrom);
            result = "success";
            log.atInfo().setMessage("FX rate refreshed")
                    .addKeyValue("fxRateId", saved.getId())
                    .addKeyValue("rate", saved.getRate().toPlainString())
                    .addKeyValue("validFrom", saved.getValidFrom())
                    .log();
            return saved;
        } finally {
            // Alerta operacional: refresh falhando = USD bloqueia quando a taxa vigente passar da janela.
            meterRegistry.counter("credit.fx.refresh", "result", result).increment();
        }
    }

    private void countAttempt(String result) {
        meterRegistry.counter("credit.fx.quote.attempts", "result", result).increment();
    }

    private FxQuote fetchWithRetry() {
        Exception lastFailure = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            Future<FxQuote> call = executor.submit(() -> quoteClient.fetchQuote(BASE, QUOTE));
            try {
                FxQuote quote = call.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
                countAttempt("success");
                return quote;
            } catch (TimeoutException e) {
                call.cancel(true);
                countAttempt("timeout");
                lastFailure = e;
                log.warn("FX quote attempt {}/{} timed out after {}", attempt, maxAttempts, timeout);
            } catch (ExecutionException e) {
                countAttempt("error");
                lastFailure = e.getCause() instanceof Exception cause ? cause : e;
                log.warn("FX quote attempt {}/{} failed: {}", attempt, maxAttempts, lastFailure.toString());
            } catch (InterruptedException e) {
                call.cancel(true);
                Thread.currentThread().interrupt();
                throw new FxProviderUnavailableException("Interrupted while waiting for the FX provider", e);
            }
            if (attempt < maxAttempts) {
                pause(backoff.multipliedBy(attempt)); // backoff linear: 1x, 2x, ...
            }
        }
        throw new FxProviderUnavailableException(
                "FX provider unavailable after " + maxAttempts + " attempts", lastFailure);
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FxProviderUnavailableException("Interrupted during FX retry backoff", e);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
