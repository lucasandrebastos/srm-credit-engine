package com.srm.credit_engine.application;

import com.srm.credit_engine.application.port.out.ReceivableRepository;
import com.srm.credit_engine.application.port.out.SettlementRepository;
import com.srm.credit_engine.domain.exception.IdempotencyConflictException;
import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import com.srm.credit_engine.domain.exception.ReceivableNotFoundException;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.model.Settlement;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import com.srm.credit_engine.domain.pricing.PricingResult;
import com.srm.credit_engine.domain.pricing.TermCalculator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SettleReceivableUseCase {

    private final ReceivableRepository receivableRepository;
    private final SettlementRepository settlementRepository;
    private final PricingEngine pricingEngine;
    private final CurrentFxRateResolver fxRateResolver;
    private final Clock clock;
    private final TransactionTemplate writeTransaction;
    private final TransactionTemplate readTransaction;
    private final SettlementObserver observer;

    SettleReceivableUseCase(
            ReceivableRepository receivableRepository,
            SettlementRepository settlementRepository,
            PricingEngine pricingEngine,
            CurrentFxRateResolver fxRateResolver,
            Clock clock,
            PlatformTransactionManager transactionManager,
            SettlementObserver observer) {
        this.receivableRepository = Objects.requireNonNull(receivableRepository);
        this.settlementRepository = Objects.requireNonNull(settlementRepository);
        this.pricingEngine = Objects.requireNonNull(pricingEngine);
        this.fxRateResolver = Objects.requireNonNull(fxRateResolver);
        this.clock = Objects.requireNonNull(clock);
        this.observer = Objects.requireNonNull(observer);
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
    }

    /**
     * O instante da liquidação não faz parte do comando: ele é definido pelo relógio do servidor
     * (SPEC item 4), pois determina o prazo e a taxa de câmbio vigente e não pode ser escolhido pelo cliente.
     */
    public record SettleCommand(
            String idempotencyKey,
            Long receivableId,
            String paymentCurrency) {
    }

    /**
     * {@code created} distingue a liquidação gravada agora (HTTP 201) do replay de uma requisição
     * já processada com a mesma chave (HTTP 200).
     */
    public record SettlementOutcome(SettlementResult settlement, boolean created) {

        static SettlementOutcome created(Settlement settlement) {
            return new SettlementOutcome(SettlementResult.from(settlement), true);
        }

        static SettlementOutcome replayed(Settlement settlement) {
            return new SettlementOutcome(SettlementResult.from(settlement), false);
        }
    }

    /** Pedido já validado e normalizado. */
    private record ValidRequest(IdempotencyKey key, Long receivableId, CurrencyCode paymentCurrency, String hash) {
    }

    /**
     * Liquida em uma transação. Se uma requisição concorrente vencer a disputa pelo mesmo recebível
     * (optimistic locking) ou pela mesma chave (UNIQUE), esta transação é desfeita e o resultado é
     * decidido relendo o banco numa transação nova: replay, conflito de chave ou recebível já liquidado.
     */
    public SettlementOutcome execute(SettleCommand command) {
        Objects.requireNonNull(command, "command is required");
        SettlementObserver.Observation observation = observer.start(command);
        try {
            SettlementOutcome outcome = settleOnce(validate(command));
            observation.succeeded(outcome);
            return outcome;
        } catch (Throwable failure) {
            observation.failed(failure);
            throw failure;
        }
    }

    private static ValidRequest validate(SettleCommand command) {
        IdempotencyKey key = new IdempotencyKey(command.idempotencyKey());
        Long receivableId = Objects.requireNonNull(command.receivableId(), "receivableId is required");
        if (receivableId <= 0) {
            throw new IllegalArgumentException("receivableId must be greater than zero");
        }
        CurrencyCode paymentCurrency = CurrencyCode.paymentCurrencyOf(command.paymentCurrency());
        return new ValidRequest(
                key, receivableId, paymentCurrency, SettlementRequestFingerprint.of(receivableId, paymentCurrency));
    }

    private SettlementOutcome settleOnce(ValidRequest request) {
        try {
            return writeTransaction.execute(status -> settle(request));
        } catch (OptimisticLockingFailureException | DataIntegrityViolationException concurrentWrite) {
            return readTransaction.execute(status -> resolveConcurrentWrite(concurrentWrite, request));
        }
    }

    private SettlementOutcome settle(ValidRequest request) {
        // A liquidação é o próprio registro de idempotência: mesma chave devolve o resultado gravado.
        Optional<Settlement> previous = settlementRepository.findByIdempotencyKey(request.key().value());
        if (previous.isPresent()) {
            return replayOrReject(previous.get(), request);
        }

        Receivable receivable = receivableRepository
                .findById(request.receivableId())
                .orElseThrow(() -> new ReceivableNotFoundException(request.receivableId()));

        // Muda o estado só em memória, antes da precificação: recebível já liquidado é 409 mesmo
        // quando o câmbio está indisponível. A gravação acontece em update(), mais abaixo.
        receivable.settle();

        Instant settledAt = Instant.now(clock);
        int termMonths = TermCalculator.termInMonths(settledAt, receivable.getDueDate());

        // C3: a taxa gravada é quantos BRL valem 1 USD. USD = valor presente em BRL já arredondado / essa taxa.
        FxRate fxRate = request.paymentCurrency() == CurrencyCode.USD
                ? fxRateResolver.usdBrlAt(settledAt)
                : null;
        // A precificação usa a taxa na mesma escala em que ela é gravada na liquidação.
        BigDecimal fxRateBrlPerUsd = fxRate != null
                ? fxRate.getRate().setScale(Settlement.RATE_SCALE, RoundingMode.HALF_EVEN)
                : null;

        PricingResult pricing = pricingEngine.price(
                receivable.getType(),
                receivable.getFaceValueBrl(),
                null,
                termMonths,
                request.paymentCurrency(),
                fxRateBrlPerUsd);

        // Gravado ANTES do INSERT: o UPDATE ... WHERE version = ? é o ponto de disputa. A requisição
        // perdedora espera o commit da vencedora, afeta 0 linhas e recebe OptimisticLockingFailure.
        receivableRepository.update(receivable);

        Settlement settlement = Settlement.create(
                receivable.getId(),
                termMonths,
                pricing,
                fxRate != null ? fxRate.getId() : null,
                request.key().value(),
                request.hash(),
                settledAt);
        return SettlementOutcome.created(settlementRepository.add(settlement));
    }

    private SettlementOutcome resolveConcurrentWrite(RuntimeException concurrentWrite, ValidRequest request) {
        Optional<Settlement> sameKey = settlementRepository.findByIdempotencyKey(request.key().value());
        if (sameKey.isPresent()) {
            // Duplo clique / retry simultâneo: as duas chamadas recebem a mesma liquidação.
            return replayOrReject(sameKey.get(), request);
        }
        if (settlementRepository.findByReceivableId(request.receivableId()).isPresent()) {
            throw new ReceivableAlreadySettledException(request.receivableId(), concurrentWrite);
        }
        // Nenhuma liquidação concorrente explica o erro: não mascarar (ex.: CHECK violado por bug).
        throw concurrentWrite;
    }

    private static SettlementOutcome replayOrReject(Settlement existing, ValidRequest request) {
        if (!existing.wasRequestedWith(request.hash())) {
            throw new IdempotencyConflictException(existing.idempotencyKey());
        }
        return SettlementOutcome.replayed(existing);
    }
}
