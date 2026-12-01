package com.srm.credit_engine.domain.pricing;



import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class PricingEngine {

    private final Map<ReceivableType, PricingStrategy> strategies;

    public PricingEngine(List<PricingStrategy> strategyList) {
        this.strategies = new EnumMap<>(ReceivableType.class);
        for (PricingStrategy strategy : strategyList) {
            this.strategies.put(strategy.supportedType(), strategy);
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
        PricingStrategy strategy = strategies.get(type);
        if (strategy == null) {
            throw new IllegalArgumentException("Unsupported receivable type: " + type);
        }

        BigDecimal normalizedFaceValue = faceValueBrl.setScale(2, RoundingMode.HALF_EVEN);
        BigDecimal presentValueBrl = strategy.calculatePresentValueBrl(
                normalizedFaceValue,
                baseRate,
                termMonths
        );
        BigDecimal discountAmountBrl = normalizedFaceValue
                .subtract(presentValueBrl)
                .setScale(2, RoundingMode.HALF_EVEN);

        if (settlementCurrency == CurrencyCode.BRL) {
            return new PricingResult(
                    normalizedFaceValue,
                    presentValueBrl,
                    discountAmountBrl,
                    CurrencyCode.BRL,
                    BigDecimal.ONE,
                    presentValueBrl
            );
        }

        if (settlementCurrency == CurrencyCode.USD) {
            if (fxRateBrlPerUsd == null || fxRateBrlPerUsd.compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("fxRateBrlPerUsd must be greater than zero for USD settlement");
            }
            BigDecimal convertedUsd = presentValueBrl
                    .divide(fxRateBrlPerUsd, MathContext.DECIMAL128)
                    .setScale(2, RoundingMode.HALF_EVEN);

            return new PricingResult(
                    normalizedFaceValue,
                    presentValueBrl,
                    discountAmountBrl,
                    CurrencyCode.USD,
                    fxRateBrlPerUsd,
                    convertedUsd
            );
        }

        throw new IllegalArgumentException("Unsupported settlement currency: " + settlementCurrency);
    }
}