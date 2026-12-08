package com.srm.credit_engine.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.application.port.out.FxQuote;
import com.srm.credit_engine.application.port.out.FxQuoteClient;
import com.srm.credit_engine.application.port.out.FxRateProvider;
import com.srm.credit_engine.domain.exception.FxProviderUnavailableException;
import com.srm.credit_engine.domain.model.FxRate;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Timeout, retry e "grava uma vez só", com um provedor roteirizado (sem rede, sem banco). */
class FxRateRefresherTest {

    private static final Instant NOW = Instant.parse("2026-12-07T16:00:00Z");
    private static final Instant QUOTED_AT = Instant.parse("2026-12-07T15:59:30Z");
    private static final Duration TIMEOUT = Duration.ofMillis(100);
    private static final int MAX_ATTEMPTS = 3;

    private ScriptedQuoteClient client;
    private RecordingRateProvider provider;
    private FxRateRefresher refresher;
    private SimpleMeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        client = new ScriptedQuoteClient();
        provider = new RecordingRateProvider();
        refresher = new FxRateRefresher(client, provider, Clock.fixed(NOW, ZoneOffset.UTC),
                TIMEOUT, MAX_ATTEMPTS, Duration.ofMillis(1), meterRegistry);
    }

    @AfterEach
    void tearDown() {
        refresher.shutdown();
    }

    @Test
    void persistsTheQuoteOnceWithTheProviderValidity() {
        client.then(() -> quote("5.4321", QUOTED_AT));

        FxRate rate = refresher.refreshUsdBrl();

        assertThat(rate.getRate()).isEqualByComparingTo("5.4321");
        assertThat(client.calls()).isEqualTo(1);
        assertThat(provider.registrations).hasSize(1);
        assertThat(provider.registrations.getFirst().getValidFrom()).isEqualTo(QUOTED_AT);
    }

    @Test
    void cancelsASlowCallAndRetriesWithoutWaitingForIt() throws InterruptedException {
        CountDownLatch slowCallInterrupted = new CountDownLatch(1);
        client.then(() -> {
            try {
                Thread.sleep(Duration.ofSeconds(5));
            } catch (InterruptedException e) {
                slowCallInterrupted.countDown();
                Thread.currentThread().interrupt();
            }
            return quote("9.9999", QUOTED_AT); // resposta tardia: nunca pode ser gravada
        }).then(() -> quote("5.4321", QUOTED_AT));

        long start = System.nanoTime();
        FxRate rate = refresher.refreshUsdBrl();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(rate.getRate()).isEqualByComparingTo("5.4321");
        assertThat(client.calls()).isEqualTo(2);
        assertThat(provider.registrations).hasSize(1);
        assertThat(elapsed).isLessThan(Duration.ofSeconds(2));
        assertThat(slowCallInterrupted.await(1, TimeUnit.SECONDS))
                .as("the timed-out call must be cancelled, not left running")
                .isTrue();
        assertThat(count("credit.fx.quote.attempts", "timeout")).isEqualTo(1);
        assertThat(count("credit.fx.quote.attempts", "success")).isEqualTo(1);
        assertThat(count("credit.fx.refresh", "success")).isEqualTo(1);
    }

    @Test
    void retriesATransientFailure() {
        client.then(() -> {
            throw new IllegalStateException("connection reset");
        }).then(() -> quote("5.4321", QUOTED_AT));

        refresher.refreshUsdBrl();

        assertThat(client.calls()).isEqualTo(2);
        assertThat(provider.registrations).hasSize(1);
    }

    @Test
    void givesUpAfterMaxAttemptsWithoutPersistingAnything() {
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            client.then(() -> {
                throw new IllegalStateException("provider down");
            });
        }

        assertThatThrownBy(() -> refresher.refreshUsdBrl())
                .isInstanceOf(FxProviderUnavailableException.class)
                .hasMessageContaining("after 3 attempts")
                .hasCauseInstanceOf(IllegalStateException.class);
        assertThat(client.calls()).isEqualTo(MAX_ATTEMPTS);
        assertThat(provider.registrations).isEmpty();
        assertThat(count("credit.fx.quote.attempts", "error")).isEqualTo(MAX_ATTEMPTS);
        assertThat(count("credit.fx.refresh", "failure")).isEqualTo(1);
        assertThat(count("credit.fx.refresh", "success")).isZero();
    }

    private double count(String meter, String result) {
        var counter = meterRegistry.find(meter).tag("result", result).counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    void invalidQuoteIsNotRetriedNorPersisted() {
        client.then(() -> quote("0", QUOTED_AT));

        assertThatThrownBy(() -> refresher.refreshUsdBrl())
                .isInstanceOf(FxProviderUnavailableException.class)
                .hasMessageContaining("invalid quote");
        assertThat(client.calls()).isEqualTo(1);
        assertThat(provider.registrations).isEmpty();
    }

    @Test
    void quoteWithoutTimestampIsValidFromTheServerClock() {
        client.then(() -> quote("5.4321", null));

        refresher.refreshUsdBrl();

        assertThat(provider.registrations.getFirst().getValidFrom()).isEqualTo(NOW);
    }

    private static FxQuote quote(String rate, Instant quotedAt) {
        return new FxQuote("USD", "BRL", new BigDecimal(rate), quotedAt);
    }

    /** Cada chamada consome o próximo comportamento roteirizado. */
    private static final class ScriptedQuoteClient implements FxQuoteClient {

        private final Deque<Supplier<FxQuote>> script = new ArrayDeque<>();
        private final AtomicInteger calls = new AtomicInteger();

        ScriptedQuoteClient then(Supplier<FxQuote> behaviour) {
            script.addLast(behaviour);
            return this;
        }

        int calls() {
            return calls.get();
        }

        @Override
        public FxQuote fetchQuote(String baseCurrency, String quoteCurrency) {
            calls.incrementAndGet();
            Supplier<FxQuote> next;
            synchronized (script) {
                next = script.pollFirst();
            }
            if (next == null) {
                throw new AssertionError("unexpected extra call to the FX provider");
            }
            return next.get();
        }
    }

    private static final class RecordingRateProvider implements FxRateProvider {

        private final List<FxRate> registrations = new ArrayList<>();

        @Override
        public synchronized FxRate registerRate(
                String baseCurrency, String quoteCurrency, BigDecimal rate, Instant validFrom) {
            FxRate saved = new FxRate((long) registrations.size() + 1, baseCurrency, quoteCurrency, rate,
                    validFrom, NOW);
            registrations.add(saved);
            return saved;
        }

        @Override
        public FxRate getLatestRate(String baseCurrency, String quoteCurrency, Instant asOf) {
            throw new UnsupportedOperationException("not used by the refresher");
        }
    }
}
