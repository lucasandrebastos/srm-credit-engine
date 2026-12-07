package com.srm.credit_engine.infrastructure.persistence ;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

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

    @Column(name = "base_rate", nullable = false, precision = 19, scale = 6, updatable = false)
    private BigDecimal baseRate;

    @Column(name = "spread_rate", nullable = false, precision = 19, scale = 6, updatable = false)
    private BigDecimal spreadRate;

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

    @Column(name = "settled_at", nullable = false, updatable = false)
    private Instant settledAt;

    protected SettlementJpaEntity() {
    }

    public SettlementJpaEntity(
            Long receivableId,
            String paymentCurrency,
            BigDecimal baseRate,
            BigDecimal spreadRate,
            BigDecimal fxRateUsed,
            BigDecimal presentValueBrl,
            BigDecimal discountAmountBrl,
            BigDecimal settledAmount,
            String idempotencyKey,
            Instant settledAt) {
        this.receivableId = receivableId;
        this.paymentCurrency = paymentCurrency;
        this.baseRate = baseRate;
        this.spreadRate = spreadRate;
        this.fxRateUsed = fxRateUsed;
        this.presentValueBrl = presentValueBrl;
        this.discountAmountBrl = discountAmountBrl;
        this.settledAmount = settledAmount;
        this.idempotencyKey = idempotencyKey;
        this.settledAt = settledAt;
    }

    @PrePersist
    void prePersist() {
        if (this.settledAt == null) {
            this.settledAt = Instant.now();
        }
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

    public BigDecimal getBaseRate() {
        return baseRate;
    }

    public BigDecimal getSpreadRate() {
        return spreadRate;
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

    public Instant getSettledAt() {
        return settledAt;
    }
}