package com.srm.credit_engine.domain.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CompoundDiscountPricingStrategyTest {

    private static final BigDecimal BASE_RATE = new BigDecimal("0.01");

    private final PricingStrategy duplicata = new DuplicataMercantilStrategy();
    private final PricingStrategy cheque = new ChequePreDatadoStrategy();

    @Nested
    class SpreadByType {

        @Test
        void eachTypeHasItsOwnSpread() {
            assertThat(duplicata.supportedType()).isEqualTo(ReceivableType.DUPLICATA_MERCANTIL);
            assertThat(duplicata.spreadRate()).isEqualByComparingTo("0.015");
            assertThat(cheque.supportedType()).isEqualTo(ReceivableType.CHEQUE_PRE_DATADO);
            assertThat(cheque.spreadRate()).isEqualByComparingTo("0.025");
        }

        @Test
        void sameReceivableIsDiscountedMoreAsChequeThanAsDuplicata() {
            assertThat(duplicata.calculatePresentValueBrl(new BigDecimal("101.50"), BASE_RATE, 1))
                    .isEqualTo(new BigDecimal("99.02"));
            assertThat(cheque.calculatePresentValueBrl(new BigDecimal("101.50"), BASE_RATE, 1))
                    .isEqualTo(new BigDecimal("98.07"));
        }

        @Test
        void zeroBaseRateDiscountsBySpreadOnly() {
            assertThat(duplicata.calculatePresentValueBrl(new BigDecimal("101.50"), BigDecimal.ZERO, 1))
                    .isEqualTo(new BigDecimal("100.00"));
        }
    }

    @Nested
    class Rounding {

        @ParameterizedTest(name = "{0} / 1.6 = {1} -> {2}")
        @CsvSource({
                "10.12, 6.325, 6.32",
                "10.20, 6.375, 6.38",
        })
        void exactHalfCentTiesRoundToEven(String faceValue, String exactValue, String expected) {
            BigDecimal tieBaseRate = new BigDecimal("0.585");

            BigDecimal presentValue = duplicata.calculatePresentValueBrl(new BigDecimal(faceValue), tieBaseRate, 1);

            assertThat(new BigDecimal(faceValue).divide(new BigDecimal("1.6"))).isEqualByComparingTo(exactValue);
            assertThat(presentValue).isEqualTo(new BigDecimal(expected));
        }

        @Test
        void discountFactorIsNotRoundedBeforeTheFinalResult() {
            BigDecimal presentValue = duplicata.calculatePresentValueBrl(new BigDecimal("10000000.00"), BASE_RATE, 12);

            assertThat(presentValue).isEqualTo(new BigDecimal("7435558.85"));
        }

        @Test
        void longTermKeepsPrecision() {
            assertThat(duplicata.calculatePresentValueBrl(new BigDecimal("1000000.00"), BASE_RATE, 360))
                    .isEqualTo(new BigDecimal("137.85"));
        }

        @Test
        void resultAlwaysHasTwoDecimalPlaces() {
            assertThat(duplicata.calculatePresentValueBrl(new BigDecimal("101.50"), BigDecimal.ZERO, 1).scale())
                    .isEqualTo(2);
        }
    }

    @Nested
    class InvalidInputs {

        @ParameterizedTest
        @CsvSource({"0", "0.00", "-0.01"})
        void rejectsNonPositiveFaceValue(String faceValue) {
            assertThatThrownBy(() -> duplicata.calculatePresentValueBrl(new BigDecimal(faceValue), BASE_RATE, 1))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("faceValue");
        }

        @Test
        void rejectsMissingFaceValue() {
            assertThatThrownBy(() -> cheque.calculatePresentValueBrl(null, BASE_RATE, 1))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("faceValue");
        }

        @Test
        void rejectsNegativeBaseRate() {
            assertThatThrownBy(() -> duplicata.calculatePresentValueBrl(BigDecimal.TEN, new BigDecimal("-0.001"), 1))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("baseRate");
        }

        @ParameterizedTest
        @CsvSource({"0", "-1"})
        void rejectsNonPositiveTerm(int termMonths) {
            assertThatThrownBy(() -> cheque.calculatePresentValueBrl(BigDecimal.TEN, BASE_RATE, termMonths))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("termMonths");
        }
    }
}
