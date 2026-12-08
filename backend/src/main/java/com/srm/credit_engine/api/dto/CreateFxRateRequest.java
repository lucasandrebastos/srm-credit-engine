package com.srm.credit_engine.api.dto;

import com.srm.credit_engine.application.dto.FxRateCommand;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/** rate é quantas unidades de quoteCurrency valem 1 baseCurrency; schema NUMERIC(19,6). */
public record CreateFxRateRequest(
        @NotBlank @Size(min = 3, max = 3) String baseCurrency,
        @NotBlank @Size(min = 3, max = 3) String quoteCurrency,
        @NotNull @Positive @Digits(integer = 13, fraction = 6) BigDecimal rate,
        Instant validFrom) {

    public FxRateCommand toCommand() {
        return new FxRateCommand(baseCurrency, quoteCurrency, rate, validFrom);
    }
}
