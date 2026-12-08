package com.srm.credit_engine.api.controller;

import com.srm.credit_engine.api.dto.RegisterReceivableRequest;
import com.srm.credit_engine.application.dto.ReceivableResult;
import com.srm.credit_engine.application.usecase.GetReceivableUseCase;
import com.srm.credit_engine.application.usecase.RegisterReceivableUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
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

    private final RegisterReceivableUseCase registerUseCase;
    private final GetReceivableUseCase getUseCase;

    public ReceivableController(RegisterReceivableUseCase registerUseCase, GetReceivableUseCase getUseCase) {
        this.registerUseCase = registerUseCase;
        this.getUseCase = getUseCase;
    }

    @PostMapping
    @Operation(summary = "Cadastra um recebível",
            description = "Vencimento deve ser posterior à data da operação (fuso America/Sao_Paulo).")
    public ResponseEntity<ReceivableResult> register(@Valid @RequestBody RegisterReceivableRequest request) {
        ReceivableResult created = registerUseCase.execute(request.toCommand());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta um recebível")
    public ReceivableResult get(@PathVariable Long id) {
        return getUseCase.execute(id);
    }
}
