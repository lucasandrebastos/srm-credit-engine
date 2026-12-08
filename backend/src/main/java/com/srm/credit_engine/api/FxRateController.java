package com.srm.credit_engine.api;

import com.srm.credit_engine.application.FxRateService;
import com.srm.credit_engine.application.FxRateService.FxRateCommand;
import com.srm.credit_engine.application.FxRateService.FxRateResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/fx-rates")
public class FxRateController {

    private final FxRateService fxRateService;

    public FxRateController(FxRateService fxRateService) {
        this.fxRateService = fxRateService;
    }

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

    @PostMapping
    public ResponseEntity<FxRateResult> create(@Valid @RequestBody CreateFxRateRequest request) {
        FxRateResult created = fxRateService.register(request.toCommand());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** Integração (mockada) com o provedor: timeout + retry na leitura; 503 se ele não responder. */
    @PostMapping("/refresh")
    public ResponseEntity<FxRateResult> refresh() {
        return ResponseEntity.status(HttpStatus.CREATED).body(fxRateService.refreshUsdBrl());
    }

    @GetMapping("/latest")
    public ResponseEntity<FxRateResult> latest(
            @RequestParam String baseCurrency,
            @RequestParam String quoteCurrency,
            @RequestParam(required = false) Instant asOf) {
        return ResponseEntity.ok(fxRateService.latest(baseCurrency, quoteCurrency, asOf));
    }
}