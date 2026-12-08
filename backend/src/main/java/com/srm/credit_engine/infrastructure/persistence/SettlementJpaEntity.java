package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.domain.model.Settlement;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Registro imutável de uma liquidação: guarda todos os insumos e resultados do cálculo.
 * Não há setters; o banco rejeita UPDATE/DELETE (trigger da migração V2).
 * A linha também é o registro de idempotência ({@code idempotencyKey} único + {@code requestHash}).
 */
@Entity
@Table(name = "settlements")
public class SettlementJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "receivable_id", nullable = false, unique = true, updatable = false)
    private Long receivableId;

    @Column(name = "payment_currency", nullable = false, length = 8, updatable = false)
    private String paymentCurrency;

    @Column(name = "term_months", nullable = false, updatable = false)
    private Integer termMonths;

    @Column(name = "base_rate", nullable = false, precision = 19, scale = 6, updatable = false)
    private BigDecimal baseRate;

    @Column(name = "spread_rate", nullable = false, precision = 19, scale = 6, updatable = false)
    private BigDecimal spreadRate;

    /** Taxa vigente usada (null em BRL). */
    @Column(name = "fx_rate_id", updatable = false)
    private Long fxRateId;

    @Column(name = "fx_rate_used", nullable = false, precision = 19, scale = 6, updatable = false)
    private BigDecimal fxRateUsed;

    @Column(name = "present_value_brl", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal presentValueBrl;

    @Column(name = "discount_amount_brl", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal discountAmountBrl;

    @Column(name = "settled_amount", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal settledAmount;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @Column(name = "settled_at", nullable = false, updatable = false)
    private Instant settledAt;

    protected SettlementJpaEntity() {
    }

    public SettlementJpaEntity(
            Long receivableId,
            String paymentCurrency,
            int termMonths,
            BigDecimal baseRate,
            BigDecimal spreadRate,
            Long fxRateId,
            BigDecimal fxRateUsed,
            BigDecimal presentValueBrl,
            BigDecimal discountAmountBrl,
            BigDecimal settledAmount,
            String idempotencyKey,
            String requestHash,
            Instant settledAt) {
        this.receivableId = receivableId;
        this.paymentCurrency = paymentCurrency;
        this.termMonths = termMonths;
        this.baseRate = baseRate;
        this.spreadRate = spreadRate;
        this.fxRateId = fxRateId;
        this.fxRateUsed = fxRateUsed;
        this.presentValueBrl = presentValueBrl;
        this.discountAmountBrl = discountAmountBrl;
        this.settledAmount = settledAmount;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        // O instante vem do relógio do servidor no caso de uso; sem valor padrão escondido aqui.
        this.settledAt = Objects.requireNonNull(settledAt, "settledAt is required");
    }

    static SettlementJpaEntity fromNew(Settlement s) {
        return new SettlementJpaEntity(
                s.receivableId(),
                s.paymentCurrency(),
                s.termMonths(),
                s.baseRate(),
                s.spreadRate(),
                s.fxRateId(),
                s.fxRateUsed(),
                s.presentValueBrl(),
                s.discountAmountBrl(),
                s.settledAmount(),
                s.idempotencyKey(),
                s.requestHash(),
                s.settledAt());
    }

    Settlement toDomain() {
        return new Settlement(
                id,
                receivableId,
                paymentCurrency,
                termMonths,
                baseRate,
                spreadRate,
                fxRateId,
                fxRateUsed,
                presentValueBrl,
                discountAmountBrl,
                settledAmount,
                idempotencyKey,
                requestHash,
                settledAt);
    }

    public Long getId() {
        return id;
    }

    public Long getReceivableId() {
        return receivableId;
    }

    public String getPaymentCurrency() {
        return paymentCurrency;
    }

    public Integer getTermMonths() {
        return termMonths;
    }

    public BigDecimal getBaseRate() {
        return baseRate;
    }

    public BigDecimal getSpreadRate() {
        return spreadRate;
    }

    public Long getFxRateId() {
        return fxRateId;
    }

    public BigDecimal getFxRateUsed() {
        return fxRateUsed;
    }

    public BigDecimal getPresentValueBrl() {
        return presentValueBrl;
    }

    public BigDecimal getDiscountAmountBrl() {
        return discountAmountBrl;
    }

    public BigDecimal getSettledAmount() {
        return settledAmount;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Instant getSettledAt() {
        return settledAt;
    }
}
