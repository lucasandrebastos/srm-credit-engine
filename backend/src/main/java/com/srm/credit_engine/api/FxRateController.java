package com.srm.credit_engine.api;

import com.srm.credit_engine.application.FxRateService;
import com.srm.credit_engine.application.FxRateService.FxRateCommand;
import com.srm.credit_engine.application.FxRateService.FxRateResult;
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

    public record CreateFxRateRequest(
            String baseCurrency,
            String quoteCurrency,
            BigDecimal rate,
            Instant validFrom) {

        public FxRateCommand toCommand() {
            return new FxRateCommand(baseCurrency, quoteCurrency, rate, validFrom);
        }
    }

    @PostMapping
    public ResponseEntity<FxRateResult> create(@RequestBody CreateFxRateRequest request) {
        FxRateResult created = fxRateService.register(request.toCommand());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/latest")
    public ResponseEntity<FxRateResult> latest(
            @RequestParam String baseCurrency,
            @RequestParam String quoteCurrency,
            @RequestParam(required = false) Instant asOf) {
        return ResponseEntity.ok(fxRateService.latest(baseCurrency, quoteCurrency, asOf));
    }
}