package com.srm.credit_engine.application;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    public SettleReceivableUseCase(
            ReceivableJpaRepository receivableRepository,
            SettlementJpaRepository settlementRepository,
            PricingEngine pricingEngine,
            FxRateProvider fxRateProvider,
            Clock clock) {
        this.receivableRepository = Objects.requireNonNull(receivableRepository);
        this.settlementRepository = Objects.requireNonNull(settlementRepository);
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.fxRateProvider = Objects.requireNonNull(fxRateProvider);
        this.clock = Objects.requireNonNull(clock);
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

    @Transactional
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

        // A liquidação é o próprio registro de idempotência: mesma chave devolve o resultado gravado.
        Optional<SettlementJpaEntity> previous = settlementRepository.findByIdempotencyKey(idempotencyKey);
        if (previous.isPresent()) {
            if (!previous.get().getRequestHash().equals(requestHash)) {
                throw new IllegalStateException("Idempotency key reused with different request parameters");
            }
            return toResult(previous.get());
        }

        ReceivableJpaEntity receivable = receivableRepository
                .findByIdForUpdate(receivableId)
                .orElseThrow(() -> new IllegalArgumentException("Receivable not found: " + receivableId));

        if (receivable.getStatus() == ReceivableStatus.SETTLED) {
            throw new IllegalStateException("Receivable already settled: " + receivableId);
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
        receivableRepository.save(receivable);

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
