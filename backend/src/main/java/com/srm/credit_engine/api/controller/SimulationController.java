package com.srm.credit_engine.api.controller;

import com.srm.credit_engine.api.dto.SimulateRequest;
import com.srm.credit_engine.application.dto.SimulationResult;
import com.srm.credit_engine.application.usecase.SimulateReceivableUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/simulations")
@Tag(name = "Simulations", description = "Cálculo do valor líquido, sem efeito colateral")
public class SimulationController {

    private final SimulateReceivableUseCase simulateUseCase;

    public SimulationController(SimulateReceivableUseCase simulateUseCase) {
        this.simulateUseCase = simulateUseCase;
    }

    /**
     * POST porque é um cálculo com corpo estruturado, não uma leitura de recurso; nada é persistido.
     * Usa o mesmo relógio e a mesma taxa vigente da liquidação, então o valor simulado é o liquidado.
     */
    @PostMapping
    @Operation(summary = "Simula o valor líquido de um recebível",
            description = "Não persiste nada. paymentCurrency ausente significa BRL.")
    public SimulationResult simulate(@Valid @RequestBody SimulateRequest request) {
        return simulateUseCase.execute(request.toCommand());
    }
}
