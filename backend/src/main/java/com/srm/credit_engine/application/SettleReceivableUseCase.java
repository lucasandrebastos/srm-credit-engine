package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.exception.IdempotencyConflictException;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.fx.FxRateProvider;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SettleReceivableUseCase {

    private static final BigDecimal BRL_RATE = BigDecimal.ONE.setScale(6, RoundingMode.HALF_EVEN);
    private static final int RATE_SCALE = 6;
    private static final int MONEY_SCALE = 2;

    private final ReceivableJpaRepository receivableRepository;
    private final SettlementJpaRepository settlementRepository;
    private final PricingEngine pricingEngine;
    private final FxRateProvider fxRateProvider;
    private final Clock clock;
    private final TransactionTemplate writeTransaction;
    private final TransactionTemplate readTransaction;

    public SettleReceivableUseCase(
            ReceivableJpaRepository receivableRepository,
            SettlementJpaRepository settlementRepository,
            PricingEngine pricingEngine,
            FxRateProvider fxRateProvider,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.receivableRepository = Objects.requireNonNull(receivableRepository);
        this.settlementRepository = Objects.requireNonNull(settlementRepository);
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.fxRateProvider = Objects.requireNonNull(fxRateProvider);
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

    public record SettlementResult(
            Long settlementId,
            Long receivableId,
            String status,
            String paymentCurrency,
            int termMonths,
            BigDecimal baseRate,
            BigDecimal spreadRate,
            Long fxRateId,
            BigDecimal fxRateUsed,
            BigDecimal presentValueBrl,
            BigDecimal discountAmountBrl,
            BigDecimal settledAmount,
            Instant settledAt) {
    }

    /**
     * Liquida em uma transação. Se uma requisição concorrente vencer a disputa pelo mesmo recebível
     * (optimistic locking) ou pela mesma chave (UNIQUE), esta transação é desfeita e o resultado é
     * decidido relendo o banco numa transação nova: replay, conflito de chave ou recebível já liquidado.
     */
    public SettlementResult execute(SettleCommand command) {
        Objects.requireNonNull(command, "command is required");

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

    private SettlementResult settle(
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
                ? resolveFxRate(settledAt)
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

        return toResult(settlementRepository.save(settlement));
    }

    private SettlementResult resolveConcurrentWrite(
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

    private SettlementResult replayOrReject(SettlementJpaEntity existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException(existing.getIdempotencyKey());
        }
        return toResult(existing);
    }

    private FxRate resolveFxRate(Instant asOf) {
        FxRate fxRate = fxRateProvider.getLatestRate(CurrencyCode.USD.name(), CurrencyCode.BRL.name(), asOf);
        if (fxRate == null || fxRate.getRate() == null || fxRate.getRate().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Invalid FX rate for USD/BRL");
        }
        return fxRate;
    }

    private String normalizeKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("idempotencyKey is required");
        }
        return key.trim();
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

    private SettlementResult toResult(SettlementJpaEntity s) {
        return new SettlementResult(
                s.getId(),
                s.getReceivableId(),
                ReceivableStatus.SETTLED.name(),
                s.getPaymentCurrency(),
                s.getTermMonths(),
                s.getBaseRate(),
                s.getSpreadRate(),
                s.getFxRateId(),
                s.getFxRateUsed(),
                s.getPresentValueBrl(),
                s.getDiscountAmountBrl(),
                s.getSettledAmount(),
                s.getSettledAt());
    }
}
