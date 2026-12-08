package com.srm.credit_engine.api.controller;

import com.srm.credit_engine.api.dto.CreateFxRateRequest;
import com.srm.credit_engine.application.dto.FxRateResult;
import com.srm.credit_engine.application.usecase.GetLatestFxRateUseCase;
import com.srm.credit_engine.application.usecase.RefreshFxRateUseCase;
import com.srm.credit_engine.application.usecase.RegisterFxRateUseCase;
import jakarta.validation.Valid;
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

    private final RegisterFxRateUseCase registerUseCase;
    private final RefreshFxRateUseCase refreshUseCase;
    private final GetLatestFxRateUseCase getLatestUseCase;

    public FxRateController(
            RegisterFxRateUseCase registerUseCase,
            RefreshFxRateUseCase refreshUseCase,
            GetLatestFxRateUseCase getLatestUseCase) {
        this.registerUseCase = registerUseCase;
        this.refreshUseCase = refreshUseCase;
        this.getLatestUseCase = getLatestUseCase;
    }

    @PostMapping
    public ResponseEntity<FxRateResult> create(@Valid @RequestBody CreateFxRateRequest request) {
        FxRateResult created = registerUseCase.execute(request.toCommand());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** Integração (mockada) com o provedor: timeout + retry na leitura; 503 se ele não responder. */
    @PostMapping("/refresh")
    public ResponseEntity<FxRateResult> refresh() {
        return ResponseEntity.status(HttpStatus.CREATED).body(refreshUseCase.execute());
    }

    @GetMapping("/latest")
    public ResponseEntity<FxRateResult> latest(
            @RequestParam String baseCurrency,
            @RequestParam String quoteCurrency,
            @RequestParam(required = false) Instant asOf) {
        return ResponseEntity.ok(getLatestUseCase.execute(baseCurrency, quoteCurrency, asOf));
    }
}