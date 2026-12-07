package com.srm.credit_engine.domain.pricing;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class PricingEngine {

    private static final int MONEY_SCALE = 2;

    private final BigDecimal defaultBaseRate;
    private final Map<ReceivableType, PricingStrategy> strategies;

    public PricingEngine(
            @Value("${app.pricing.default-base-rate}") BigDecimal defaultBaseRate,
            List<PricingStrategy> strategyList) {
        if (defaultBaseRate == null || defaultBaseRate.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("defaultBaseRate must be zero or greater");
        }
        this.defaultBaseRate = defaultBaseRate;
        this.strategies = new EnumMap<>(ReceivableType.class);
        for (PricingStrategy strategy : strategyList) {
            PricingStrategy previous = this.strategies.putIfAbsent(strategy.supportedType(), strategy);
            if (previous != null) {
                // Falha na inicialização: duas regras para o mesmo tipo tornariam o preço ambíguo.
                throw new IllegalStateException(
                        "Duplicate pricing strategy for " + strategy.supportedType());
            }
        }
    }

    public PricingResult price(
            ReceivableType type,
            BigDecimal faceValueBrl,
            BigDecimal baseRate,
            int termMonths,
            CurrencyCode settlementCurrency,
            BigDecimal fxRateBrlPerUsd
    ) {
        Objects.requireNonNull(type, "type is required");
        Objects.requireNonNull(settlementCurrency, "settlementCurrency is required");

        PricingStrategy strategy = strategies.get(type);
        if (strategy == null) {
            throw new IllegalArgumentException("Unsupported receivable type: " + type);
        }

        BigDecimal effectiveBaseRate = baseRate != null ? baseRate : defaultBaseRate;

        // A regra de desconto (e a validação dos seus insumos) pertence à strategy do tipo;
        // o engine só orquestra: deságio em BRL e conversão cambial no final.
        BigDecimal presentValueBrl = strategy.calculatePresentValueBrl(
                faceValueBrl, effectiveBaseRate, termMonths);

        BigDecimal normalizedFaceValue = faceValueBrl.setScale(MONEY_SCALE, RoundingMode.HALF_EVEN);
        BigDecimal discountAmountBrl = normalizedFaceValue.subtract(presentValueBrl);

        if (settlementCurrency == CurrencyCode.BRL) {
            return new PricingResult(
                    normalizedFaceValue,
                    presentValueBrl,
                    discountAmountBrl,
                    effectiveBaseRate,
                    strategy.spreadRate(),
                    CurrencyCode.BRL,
                    BigDecimal.ONE,
                    presentValueBrl
            );
        }

        if (settlementCurrency == CurrencyCode.USD) {
            if (fxRateBrlPerUsd == null || fxRateBrlPerUsd.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(
                        "fxRateBrlPerUsd must be greater than zero for USD settlement");
            }

            BigDecimal convertedUsd = presentValueBrl
                    .divide(fxRateBrlPerUsd, MathContext.DECIMAL128)
                    .setScale(MONEY_SCALE, RoundingMode.HALF_EVEN);

            return new PricingResult(
                    normalizedFaceValue,
                    presentValueBrl,
                    discountAmountBrl,
                    effectiveBaseRate,
                    strategy.spreadRate(),
                    CurrencyCode.USD,
                    fxRateBrlPerUsd,
                    convertedUsd
            );
        }

        throw new IllegalArgumentException("Unsupported settlement currency: " + settlementCurrency);
    }
}