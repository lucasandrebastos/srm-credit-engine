package com.srm.credit_engine.application.usecase;

import com.srm.credit_engine.application.dto.FxRateCommand;
import com.srm.credit_engine.application.dto.FxRateResult;
import com.srm.credit_engine.application.port.out.FxRateProvider;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Cadastro manual de taxa de câmbio. */
@Service
public class RegisterFxRateUseCase {

    private final FxRateProvider fxRateProvider;

    public RegisterFxRateUseCase(FxRateProvider fxRateProvider) {
        this.fxRateProvider = Objects.requireNonNull(fxRateProvider);
    }

    public FxRateResult execute(FxRateCommand command) {
        Objects.requireNonNull(command, "command is required");
        return FxRateResult.fromDomain(fxRateProvider.registerRate(
                command.baseCurrency(),
                command.quoteCurrency(),
                command.rate(),
                command.validFrom()));
    }
}
