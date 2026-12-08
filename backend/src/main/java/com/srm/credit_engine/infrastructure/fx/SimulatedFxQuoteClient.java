package com.srm.credit_engine.infrastructure.fx;

import com.srm.credit_engine.application.port.out.FxQuote;
import com.srm.credit_engine.application.port.out.FxQuoteClient;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Provedor de cotações mockado (o desafio permite integração simulada). Latência e disponibilidade
 * são configuráveis para demonstrar timeout, retry e o 503 sem depender de um serviço real.
 */
@Component
public class SimulatedFxQuoteClient implements FxQuoteClient {

    private final BigDecimal rate;
    private final Duration latency;
    private final boolean available;
    private final Clock clock;

    public SimulatedFxQuoteClient(
            @Value("${app.fx.simulated.rate}") BigDecimal rate,
            @Value("${app.fx.simulated.latency}") Duration latency,
            @Value("${app.fx.simulated.available}") boolean available,
            Clock clock) {
        this.rate = rate;
        this.latency = latency;
        this.available = available;
        this.clock = clock;
    }

    @Override
    public FxQuote fetchQuote(String baseCurrency, String quoteCurrency) {
        try {
            Thread.sleep(latency);
        } catch (InterruptedException e) {
            // timeout de quem chamou: devolve a thread sem completar a chamada
            Thread.currentThread().interrupt();
            throw new IllegalStateException("FX quote request interrupted", e);
        }
        if (!available) {
            throw new IllegalStateException("Simulated FX provider is unavailable");
        }
        return new FxQuote(baseCurrency, quoteCurrency, rate, clock.instant());
    }
}
