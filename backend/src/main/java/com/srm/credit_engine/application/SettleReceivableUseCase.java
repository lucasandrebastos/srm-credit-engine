package com.srm.credit_engine.application;

import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import com.srm.credit_engine.domain.pricing.PricingResult;
import com.srm.credit_engine.infrastructure.persistence.IdempotencyKeyJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.SettlementJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.IdempotencyKeyJpaRepository;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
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

    private final ReceivableJpaRepository receivableRepository;
    private final SettlementJpaRepository settlementRepository;
    private final IdempotencyKeyJpaRepository idempotencyKeyRepository;
    private final PricingEngine pricingEngine;
    private final FxRateProvider fxRateProvider;
    private final Clock clock;

    public SettleReceivableUseCase(
            ReceivableJpaRepository receivableRepository,
            SettlementJpaRepository settlementRepository,
            IdempotencyKeyJpaRepository idempotencyKeyRepository,
            PricingEngine pricingEngine,
            FxRateProvider fxRateProvider,
            Clock clock) {
        this.receivableRepository = Objects.requireNonNull(receivableRepository);
        this.settlementRepository = Objects.requireNonNull(settlementRepository);
        this.idempotencyKeyRepository = Objects.requireNonNull(idempotencyKeyRepository);
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.fxRateProvider = Objects.requireNonNull(fxRateProvider);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * O instante da liquidação não faz parte do comando: ele é definido pelo relógio do servidor
     * (SPEC item 4), pois determina a taxa de câmbio vigente e não pode ser escolhido pelo cliente.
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
            BigDecimal baseRate,
            BigDecimal spreadRate,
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

        Optional<IdempotencyKeyJpaEntity> existingKey = idempotencyKeyRepository.findById(idempotencyKey);
        if (existingKey.isPresent()) {
            IdempotencyKeyJpaEntity record = existingKey.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw new IllegalStateException("Idempotency key reused with different request parameters");
            }
            SettlementJpaEntity existingSettlement = settlementRepository
                    .findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> new IllegalStateException("Idempotency record found without settlement"));
            return toResult(existingSettlement, ReceivableStatus.SETTLED);
        }

        ReceivableJpaEntity receivable = receivableRepository
                .findByIdForUpdate(receivableId)
                .orElseThrow(() -> new IllegalArgumentException("Receivable not found: " + receivableId));

        if (receivable.getStatus() == ReceivableStatus.SETTLED) {
            throw new IllegalStateException("Receivable already settled: " + receivableId);
        }

        Instant effectiveSettledAt = Instant.now(clock);

        CurrencyCode targetCurrency = CurrencyCode.valueOf(paymentCurrency);
        // C3: a taxa gravada é quantos BRL valem 1 USD. USD = valor presente em BRL já arredondado / essa taxa.
        BigDecimal fxRateUsed = targetCurrency == CurrencyCode.BRL
                ? BRL_RATE
                : resolveFxRate(CurrencyCode.USD.name(), CurrencyCode.BRL.name(), effectiveSettledAt);

        PricingResult pricing = pricingEngine.price(
                receivable.getReceivableType(),
                receivable.getFaceValue(),
                null, // usa defaultBaseRate do PricingEngine (ou passe uma taxa base explícita se houver)
                receivable.getTermMonths(),
                targetCurrency,
                targetCurrency == CurrencyCode.USD ? fxRateUsed : null);

        receivable.markAsSettled();
        receivableRepository.save(receivable);

        SettlementJpaEntity settlement = new SettlementJpaEntity(
                receivable.getId(),
                paymentCurrency,
                pricing.baseRate().setScale(6, RoundingMode.HALF_EVEN),
                pricing.spreadRate().setScale(6, RoundingMode.HALF_EVEN),
                fxRateUsed,
                pricing.presentValueBrl().setScale(2, RoundingMode.HALF_EVEN),
                pricing.discountAmountBrl().setScale(2, RoundingMode.HALF_EVEN),
                pricing.settledAmount().setScale(2, RoundingMode.HALF_EVEN),
                idempotencyKey,
                effectiveSettledAt);

        SettlementJpaEntity savedSettlement = settlementRepository.save(settlement);

        String serializedResponse = toSerializedSummary(savedSettlement, receivable.getStatus());
        IdempotencyKeyJpaEntity idempotencyRecord = new IdempotencyKeyJpaEntity(
                idempotencyKey,
                requestHash,
                201,
                serializedResponse);
        idempotencyKeyRepository.save(idempotencyRecord);

        return toResult(savedSettlement, receivable.getStatus());
    }

    private BigDecimal resolveFxRate(String baseCurrency, String quoteCurrency, Instant asOf) {
        if (baseCurrency.equals(quoteCurrency)) {
            return BRL_RATE;
        }
        FxRate fxRate = fxRateProvider.getLatestRate(baseCurrency, quoteCurrency, asOf);
        if (fxRate == null || fxRate.getRate() == null || fxRate.getRate().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Invalid FX rate for " + baseCurrency + "/" + quoteCurrency);
        }
        return fxRate.getRate().setScale(6, RoundingMode.HALF_EVEN);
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

    private String toSerializedSummary(SettlementJpaEntity s, ReceivableStatus status) {
        return "settlementId=" + s.getId()
                + ",receivableId=" + s.getReceivableId()
                + ",status=" + status.name()
                + ",currency=" + s.getPaymentCurrency()
                + ",settledAmount=" + s.getSettledAmount();
    }

    private SettlementResult toResult(SettlementJpaEntity s, ReceivableStatus status) {
        return new SettlementResult(
                s.getId(),
                s.getReceivableId(),
                status.name(),
                s.getPaymentCurrency(),
                s.getBaseRate(),
                s.getSpreadRate(),
                s.getFxRateUsed(),
                s.getPresentValueBrl(),
                s.getDiscountAmountBrl(),
                s.getSettledAmount(),
                s.getSettledAt());
    }
}