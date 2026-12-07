package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.domain.model.FxRate;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "fx_rates")
public class FxRateJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "currency_pair", nullable = false, length = 16)
    private String currencyPair;

    @Column(name = "base_currency", nullable = false, length = 16)
    private String baseCurrency;

    @Column(name = "quote_currency", nullable = false, length = 16)
    private String quoteCurrency;

    @Column(name = "rate", nullable = false, precision = 19, scale = 6)
    private BigDecimal rate;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected FxRateJpaEntity() {
    }

    public FxRateJpaEntity(
            Long id,
            String baseCurrency,
            String quoteCurrency,
            String currencyPair,
            BigDecimal rate,
            Instant validFrom,
            Instant createdAt) {
        this.id = id;
        this.baseCurrency = baseCurrency;
        this.quoteCurrency = quoteCurrency;
        this.rate = rate;
        this.validFrom = validFrom;
        this.createdAt = createdAt;
        this.currencyPair = currencyPair;
    }

    public static FxRateJpaEntity fromDomain(FxRate domain) {
        return new FxRateJpaEntity(
                domain.getId(),
                domain.getBaseCurrency(),
                domain.getQuoteCurrency(),
                domain.getCurrencyPair(),
                domain.getRate(),
                domain.getValidFrom(),
                domain.getCreatedAt());
    }

    public FxRate toDomain() {
        return new FxRate(
                this.id,
                this.baseCurrency,
                this.quoteCurrency,
                this.rate,
                this.validFrom,
                this.createdAt);
    }
}