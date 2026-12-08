package com.srm.credit_engine.application;

import com.srm.credit_engine.application.SettleReceivableUseCase.SettleCommand;
import com.srm.credit_engine.application.SettleReceivableUseCase.SettlementOutcome;
import com.srm.credit_engine.domain.exception.FxRateUnavailableException;
import com.srm.credit_engine.domain.exception.IdempotencyConflictException;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Métricas e logs da liquidação, fora do fluxo de negócio. Um único timer {@code credit.settlement}:
 * count por outcome = volume de negócio; percentis = latência.
 */
@Component
class SettlementObserver {

    // Mesmo logger de antes da extração: dashboards e alertas filtram por ele.
    private static final Logger log = LoggerFactory.getLogger(SettleReceivableUseCase.class);

    private final MeterRegistry meterRegistry;

    SettlementObserver(MeterRegistry meterRegistry) {
        this.meterRegistry = Objects.requireNonNull(meterRegistry);
    }

    Observation start(SettleCommand command) {
        return new Observation(command, Timer.start(meterRegistry));
    }

    final class Observation {

        private final SettleCommand command;
        private final Timer.Sample sample;

        private Observation(SettleCommand command, Timer.Sample sample) {
            this.command = command;
            this.sample = sample;
        }

        void succeeded(SettlementOutcome outcome) {
            SettlementResult s = outcome.settlement();
            log.atInfo()
                    .setMessage(outcome.created() ? "Settlement created" : "Settlement replayed")
                    .addKeyValue("settlementId", s.settlementId())
                    .addKeyValue("receivableId", s.receivableId())
                    .addKeyValue("paymentCurrency", s.paymentCurrency())
                    .addKeyValue("settledAmount", s.settledAmount().toPlainString())
                    .addKeyValue("fxRateId", s.fxRateId())
                    .log();
            stop(outcome.created() ? "created" : "replayed");
        }

        void failed(Throwable failure) {
            stop(classify(failure));
        }

        private String classify(Throwable failure) {
            if (failure instanceof ReceivableAlreadySettledException) {
                log.atWarn().setMessage("Settlement rejected: receivable already settled")
                        .addKeyValue("receivableId", command.receivableId()).log();
                return "already_settled";
            }
            if (failure instanceof IdempotencyConflictException) {
                log.atWarn().setMessage("Settlement rejected: idempotency key reused with another request")
                        .addKeyValue("receivableId", command.receivableId())
                        .addKeyValue("idempotencyKey", command.idempotencyKey()).log();
                return "key_reused";
            }
            if (failure instanceof FxRateUnavailableException) {
                log.atWarn().setMessage("Settlement blocked: {}").addArgument(failure.getMessage())
                        .addKeyValue("receivableId", command.receivableId()).log();
                return "fx_unavailable";
            }
            if (failure instanceof IllegalArgumentException || failure instanceof ReceivableNotFoundException) {
                return "rejected";
            }
            return "error";
        }

        private void stop(String outcome) {
            sample.stop(Timer.builder("credit.settlement")
                    .description("Settlement requests by outcome and payment currency")
                    .tag("outcome", outcome)
                    .tag("currency", currencyTag(command.paymentCurrency()))
                    .register(meterRegistry));
        }
    }

    /** Tag com conjunto fechado de valores: entrada livre do cliente não pode criar séries novas. */
    private static String currencyTag(String rawCurrency) {
        if (rawCurrency == null || rawCurrency.isBlank()) {
            return CurrencyCode.BRL.name();
        }
        return CurrencyCode.find(rawCurrency).map(Enum::name).orElse("other");
    }
}
