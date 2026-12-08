package com.srm.credit_engine.api;

import com.srm.credit_engine.application.ReceivableService;
import com.srm.credit_engine.application.ReceivableService.ReceivableResult;
import com.srm.credit_engine.application.ReceivableService.RegisterReceivableCommand;
import com.srm.credit_engine.domain.model.ReceivableType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/receivables")
@Tag(name = "Receivables", description = "Recebíveis cedidos ao fundo (valor de face em BRL)")
public class ReceivableController {

    private final ReceivableService receivableService;

    public ReceivableController(ReceivableService receivableService) {
        this.receivableService = receivableService;
    }

    /** Limites alinhados ao schema: assignor_name VARCHAR(160), face_value NUMERIC(19,2). */
    public record RegisterReceivableRequest(
            @NotBlank @Size(max = 160) String assignorName,
            @NotNull ReceivableType type,
            @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal faceValue,
            @NotNull LocalDate dueDate) {

        RegisterReceivableCommand toCommand() {
            return new RegisterReceivableCommand(assignorName, type, faceValue, dueDate);
        }
    }

    @PostMapping
    @Operation(summary = "Cadastra um recebível",
            description = "Vencimento deve ser posterior à data da operação (fuso America/Sao_Paulo).")
    public ResponseEntity<ReceivableResult> register(@Valid @RequestBody RegisterReceivableRequest request) {
        ReceivableResult created = receivableService.register(request.toCommand());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta um recebível")
    public ReceivableResult get(@PathVariable Long id) {
        return receivableService.get(id);
    }
}
