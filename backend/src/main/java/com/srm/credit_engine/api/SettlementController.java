package com.srm.credit_engine.api;

import com.srm.credit_engine.application.SettleReceivableUseCase;
import com.srm.credit_engine.application.SettleReceivableUseCase.SettleCommand;
import com.srm.credit_engine.application.SettleReceivableUseCase.SettlementOutcome;
import com.srm.credit_engine.application.SettlementQueryService;
import com.srm.credit_engine.application.SettlementQueryService.StatementPage;
import com.srm.credit_engine.application.SettlementQueryService.StatementQuery;
import com.srm.credit_engine.application.SettlementResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** Liquidações são append-only: não existe PUT, PATCH nem DELETE nesta API. */
@RestController
@RequestMapping("/api/v1/settlements")
@Tag(name = "Settlements", description = "Liquidação idempotente e imutável de recebíveis")
public class SettlementController {

    private final SettleReceivableUseCase settleUseCase;
    private final SettlementQueryService queryService;

    public SettlementController(SettleReceivableUseCase settleUseCase, SettlementQueryService queryService) {
        this.settleUseCase = settleUseCase;
        this.queryService = queryService;
    }

    public record SettleRequest(
            @NotNull @Positive Long receivableId,
            @Pattern(regexp = "BRL|USD", message = "must be BRL or USD") String paymentCurrency) {
    }

    @PostMapping
    @Operation(summary = "Liquida um recebível",
            description = "Instante, prazo e câmbio são definidos pelo servidor. paymentCurrency ausente = BRL.")
    @ApiResponse(responseCode = "201", description = "Liquidação criada")
    @ApiResponse(responseCode = "200", description = "Replay: mesma chave e mesmo pedido já processados")
    @ApiResponse(responseCode = "409", description = "Recebível já liquidado")
    @ApiResponse(responseCode = "422", description = "Chave já usada com outro pedido")
    public ResponseEntity<SettlementResult> settle(
            @Parameter(description = "Identificador único da intenção de liquidar (até 128 caracteres)")
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody SettleRequest request) {
        SettlementOutcome outcome = settleUseCase.execute(
                new SettleCommand(idempotencyKey, request.receivableId(), request.paymentCurrency()));
        SettlementResult settlement = outcome.settlement();
        if (!outcome.created()) {
            return ResponseEntity.ok(settlement);
        }
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(settlement.settlementId())
                .toUri();
        return ResponseEntity.created(location).body(settlement);
    }

    @GetMapping
    @Operation(summary = "Extrato de liquidações",
            description = "Filtros opcionais e combináveis. from/to são datas (inclusivas) no fuso"
                    + " America/Sao_Paulo; assignor busca parte do nome sem diferenciar maiúsculas."
                    + " Ordenado da liquidação mais recente para a mais antiga.")
    @ApiResponse(responseCode = "200", description = "Página do extrato")
    @ApiResponse(responseCode = "400", description = "Filtro ou paginação inválidos")
    public StatementPage statement(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String assignor,
            @Parameter(description = "BRL ou USD") @RequestParam(required = false) String currency,
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "1 a " + SettlementQueryService.MAX_PAGE_SIZE)
            @RequestParam(defaultValue = "20") int size) {
        return queryService.statement(new StatementQuery(from, to, assignor, currency, page, size));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta uma liquidação registrada")
    public SettlementResult get(@PathVariable Long id) {
        return queryService.get(id);
    }
}
