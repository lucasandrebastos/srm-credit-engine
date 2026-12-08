package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.exception.FxRateUnavailableException;
import com.srm.credit_engine.domain.exception.IdempotencyConflictException;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import com.srm.credit_engine.domain.pricing.PricingResult;
import com.srm.credit_engine.domain.pricing.TermCalculator;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
import com.srm.credit_engine.infrastructure.persistence.SettlementJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.SettlementJpaRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SettleReceivableUseCase {

    private static final Logger log = LoggerFactory.getLogger(SettleReceivableUseCase.class);

    private static final BigDecimal BRL_RATE = BigDecimal.ONE.setScale(6, RoundingMode.HALF_EVEN);
    private static final int RATE_SCALE = 6;
    private static final int MONEY_SCALE = 2;
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final ReceivableJpaRepository receivableRepository;
    private final SettlementJpaRepository settlementRepository;
    private final PricingEngine pricingEngine;
    private final CurrentFxRateResolver fxRateResolver;
    private final Clock clock;
    private final TransactionTemplate writeTransaction;
    private final TransactionTemplate readTransaction;
    private final MeterRegistry meterRegistry;

    public SettleReceivableUseCase(
            ReceivableJpaRepository receivableRepository,
            SettlementJpaRepository settlementRepository,
            PricingEngine pricingEngine,
            CurrentFxRateResolver fxRateResolver,
            Clock clock,
            PlatformTransactionManager transactionManager,
            MeterRegistry meterRegistry) {
        this.meterRegistry = Objects.requireNonNull(meterRegistry);
        this.receivableRepository = Objects.requireNonNull(receivableRepository);
        this.settlementRepository = Objects.requireNonNull(settlementRepository);
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.fxRateResolver = Objects.requireNonNull(fxRateResolver);
        this.clock = Objects.requireNonNull(clock);
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
    }

    /**
     * O instante da liquidação não faz parte do comando: ele é definido pelo relógio do servidor
     * (SPEC item 4), pois determina o prazo e a taxa de câmbio vigente e não pode ser escolhido pelo cliente.
     */
    public record SettleCommand(
            String idempotencyKey,
            Long receivableId,
            String paymentCurrency) {
    }

    /**
     * {@code created} distingue a liquidação gravada agora (HTTP 201) do replay de uma requisição
     * já processada com a mesma chave (HTTP 200).
     */
    public record SettlementOutcome(SettlementResult settlement, boolean created) {

        static SettlementOutcome created(SettlementJpaEntity entity) {
            return new SettlementOutcome(SettlementResult.from(entity), true);
        }

        static SettlementOutcome replayed(SettlementJpaEntity entity) {
            return new SettlementOutcome(SettlementResult.from(entity), false);
        }
    }

    /**
     * Liquida em uma transação. Se uma requisição concorrente vencer a disputa pelo mesmo recebível
     * (optimistic locking) ou pela mesma chave (UNIQUE), esta transação é desfeita e o resultado é
     * decidido relendo o banco numa transação nova: replay, conflito de chave ou recebível já liquidado.
     */
    public SettlementOutcome execute(SettleCommand command) {
        Objects.requireNonNull(command, "command is required");
        Timer.Sample sample = Timer.start(meterRegistry);
        String outcome = "error";
        try {
            SettlementOutcome result = settleOnce(command);
            outcome = result.created() ? "created" : "replayed";
            logOutcome(result);
            return result;
        } catch (ReceivableAlreadySettledException e) {
            outcome = "already_settled";
            log.atWarn().setMessage("Settlement rejected: receivable already settled")
                    .addKeyValue("receivableId", command.receivableId()).log();
            throw e;
        } catch (IdempotencyConflictException e) {
            outcome = "key_reused";
            log.atWarn().setMessage("Settlement rejected: idempotency key reused with another request")
                    .addKeyValue("receivableId", command.receivableId())
                    .addKeyValue("idempotencyKey", command.idempotencyKey()).log();
            throw e;
        } catch (FxRateUnavailableException e) {
            outcome = "fx_unavailable";
            log.atWarn().setMessage("Settlement blocked: {}").addArgument(e.getMessage())
                    .addKeyValue("receivableId", command.receivableId()).log();
            throw e;
        } catch (IllegalArgumentException | ReceivableNotFoundException e) {
            outcome = "rejected";
            throw e;
        } finally {
            // Um único timer: count por outcome = volume de negócio; percentis = latência.
            sample.stop(Timer.builder("credit.settlement")
                    .description("Settlement requests by outcome and payment currency")
                    .tag("outcome", outcome)
                    .tag("currency", currencyTag(command.paymentCurrency()))
                    .register(meterRegistry));
        }
    }

    private void logOutcome(SettlementOutcome outcome) {
        SettlementResult s = outcome.settlement();
        log.atInfo()
                .setMessage(outcome.created() ? "Settlement created" : "Settlement replayed")
                .addKeyValue("settlementId", s.settlementId())
                .addKeyValue("receivableId", s.receivableId())
                .addKeyValue("paymentCurrency", s.paymentCurrency())
                .addKeyValue("settledAmount", s.settledAmount().toPlainString())
                .addKeyValue("fxRateId", s.fxRateId())
                .log();
    }

    /** Tag com conjunto fechado de valores: entrada livre do cliente não pode criar séries novas. */
    private static String currencyTag(String rawCurrency) {
        if (rawCurrency == null || rawCurrency.isBlank()) {
            return "BRL";
        }
        String normalized = rawCurrency.trim().toUpperCase(Locale.ROOT);
        return normalized.equals("BRL") || normalized.equals("USD") ? normalized : "other";
    }

    private SettlementOutcome settleOnce(SettleCommand command) {
        String idempotencyKey = normalizeKey(command.idempotencyKey());
        Long receivableId = Objects.requireNonNull(command.receivableId(), "receivableId is required");
        if (receivableId <= 0) {
            throw new IllegalArgumentException("receivableId must be greater than zero");
        }

        String paymentCurrency = normalizeCurrency(command.paymentCurrency());
        // O hash cobre apenas o que o cliente envia; assim um retry com a mesma chave é reconhecido.
        String requestHash = computeHash(receivableId, paymentCurrency);

        try {
            return writeTransaction.execute(status ->
                    settle(idempotencyKey, receivableId, paymentCurrency, requestHash));
        } catch (OptimisticLockingFailureException | DataIntegrityViolationException concurrentWrite) {
            return readTransaction.execute(status ->
                    resolveConcurrentWrite(concurrentWrite, idempotencyKey, receivableId, requestHash));
        }
    }

    private SettlementOutcome settle(
            String idempotencyKey, Long receivableId, String paymentCurrency, String requestHash) {
        // A liquidação é o próprio registro de idempotência: mesma chave devolve o resultado gravado.
        Optional<SettlementJpaEntity> previous = settlementRepository.findByIdempotencyKey(idempotencyKey);
        if (previous.isPresent()) {
            return replayOrReject(previous.get(), requestHash);
        }

        ReceivableJpaEntity receivable = receivableRepository
                .findById(receivableId)
                .orElseThrow(() -> new ReceivableNotFoundException(receivableId));

        if (receivable.getStatus() == ReceivableStatus.SETTLED) {
            throw new ReceivableAlreadySettledException(receivableId);
        }

        Instant settledAt = Instant.now(clock);
        int termMonths = TermCalculator.termInMonths(settledAt, receivable.getDueDate());

        CurrencyCode targetCurrency = CurrencyCode.valueOf(paymentCurrency);
        // C3: a taxa gravada é quantos BRL valem 1 USD. USD = valor presente em BRL já arredondado / essa taxa.
        FxRate fxRate = targetCurrency == CurrencyCode.USD
                ? fxRateResolver.usdBrlAt(settledAt)
                : null;
        BigDecimal fxRateUsed = fxRate != null
                ? fxRate.getRate().setScale(RATE_SCALE, RoundingMode.HALF_EVEN)
                : BRL_RATE;

        PricingResult pricing = pricingEngine.price(
                receivable.getReceivableType(),
                receivable.getFaceValue(),
                null,
                termMonths,
                targetCurrency,
                fxRate != null ? fxRateUsed : null);

        receivable.markAsSettled();
        // Flush ANTES do INSERT: o UPDATE ... WHERE version = ? é o ponto de disputa. A requisição
        // perdedora espera o commit da vencedora, afeta 0 linhas e recebe OptimisticLockingFailure.
        receivableRepository.saveAndFlush(receivable);

        SettlementJpaEntity settlement = new SettlementJpaEntity(
                receivable.getId(),
                paymentCurrency,
                termMonths,
                pricing.baseRate().setScale(RATE_SCALE, RoundingMode.HALF_EVEN),
                pricing.spreadRate().setScale(RATE_SCALE, RoundingMode.HALF_EVEN),
                fxRate != null ? fxRate.getId() : null,
                fxRateUsed,
                pricing.presentValueBrl().setScale(MONEY_SCALE, RoundingMode.HALF_EVEN),
                pricing.discountAmountBrl().setScale(MONEY_SCALE, RoundingMode.HALF_EVEN),
                pricing.settledAmount().setScale(MONEY_SCALE, RoundingMode.HALF_EVEN),
                idempotencyKey,
                requestHash,
                settledAt);

        return SettlementOutcome.created(settlementRepository.save(settlement));
    }

    private SettlementOutcome resolveConcurrentWrite(
            RuntimeException concurrentWrite, String idempotencyKey, Long receivableId, String requestHash) {
        Optional<SettlementJpaEntity> sameKey = settlementRepository.findByIdempotencyKey(idempotencyKey);
        if (sameKey.isPresent()) {
            // Duplo clique / retry simultâneo: as duas chamadas recebem a mesma liquidação.
            return replayOrReject(sameKey.get(), requestHash);
        }
        if (settlementRepository.findByReceivableId(receivableId).isPresent()) {
            throw new ReceivableAlreadySettledException(receivableId, concurrentWrite);
        }
        // Nenhuma liquidação concorrente explica o erro: não mascarar (ex.: CHECK violado por bug).
        throw concurrentWrite;
    }

    private SettlementOutcome replayOrReject(SettlementJpaEntity existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException(existing.getIdempotencyKey());
        }
        return SettlementOutcome.replayed(existing);
    }

    private String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("idempotencyKey is required");
        }
        String trimmed = key.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            // Sem esta checagem o valor estouraria a coluna VARCHAR(128) e viraria 500.
            throw new IllegalArgumentException(
                    "idempotencyKey must have at most " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters");
        }
        return trimmed;
    }

    private String normalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return "BRL";
        }
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("BRL") && !normalized.equals("USD")) {
            throw new IllegalArgumentException("Unsupported paymentCurrency: " + normalized);
        }
        return normalized;
    }

    private String computeHash(Long receivableId, String paymentCurrency) {
        String payload = receivableId + "|" + paymentCurrency;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

}
