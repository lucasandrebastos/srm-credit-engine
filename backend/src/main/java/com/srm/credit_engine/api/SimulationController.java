package com.srm.credit_engine.api;

import com.srm.credit_engine.application.SimulateReceivableUseCase;
import com.srm.credit_engine.application.SimulateReceivableUseCase.SimulateCommand;
import com.srm.credit_engine.application.SimulateReceivableUseCase.SimulationResult;
import com.srm.credit_engine.domain.model.ReceivableType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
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

    public record SimulateRequest(
            @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal faceValue,
            @NotNull ReceivableType type,
            @NotNull LocalDate dueDate,
            @Pattern(regexp = "BRL|USD", message = "must be BRL or USD") String paymentCurrency) {

        SimulateCommand toCommand() {
            return new SimulateCommand(faceValue, type, dueDate, paymentCurrency);
        }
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
