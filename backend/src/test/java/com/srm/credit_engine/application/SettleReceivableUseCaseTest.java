package com.srm.credit_engine.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.srm.credit_engine.application.SettleReceivableUseCase.SettleCommand;
import com.srm.credit_engine.application.SettleReceivableUseCase.SettlementResult;
import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.FxRate;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.domain.pricing.ChequePreDatadoStrategy;
import com.srm.credit_engine.domain.pricing.CurrencyCode;
import com.srm.credit_engine.domain.pricing.DuplicataMercantilStrategy;
import com.srm.credit_engine.domain.pricing.PricingEngine;
import com.srm.credit_engine.domain.pricing.PricingResult;
import com.srm.credit_engine.infrastructure.persistence.IdempotencyKeyJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.SettlementJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.IdempotencyKeyJpaRepository;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
import com.srm.credit_engine.infrastructure.persistence.SettlementJpaRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SettleReceivableUseCaseTest {

    private static final BigDecimal BASE_RATE = new BigDecimal("0.01");

    private SettleReceivableUseCase useCase;
    private Map<Long, ReceivableJpaEntity> receivablesStore;
    private Map<String, SettlementJpaEntity> settlementsByKey;
    private Map<Long, SettlementJpaEntity> settlementsByReceivable;
    private Map<String, IdempotencyKeyJpaEntity> idempotencyStore;
    private AtomicLong settlementIdSeq;
    private String requestedFxBase;
    private String requestedFxQuote;
    private Instant requestedFxAsOf;
    private MutableClock clock;

    /** Relógio de teste que pode ser avançado para simular um retry em outro instante. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-07T16:00:00Z"));
        receivablesStore = new HashMap<>();
        settlementsByKey = new HashMap<>();
        settlementsByReceivable = new HashMap<>();
        idempotencyStore = new HashMap<>();
        settlementIdSeq = new AtomicLong(1L);

        PricingEngine pricingEngine = new PricingEngine(
                BASE_RATE,
                List.of(new DuplicataMercantilStrategy(), new ChequePreDatadoStrategy())) {
            @Override
            public PricingResult price(
                    ReceivableType type,
                    BigDecimal faceValueBrl,
                    BigDecimal baseRate,
                    int termMonths,
                    CurrencyCode settlementCurrency,
                    BigDecimal fxRateBrlPerUsd) {
                // Garante compatibilidade caso o record PricingResult tenha 8 componentes:
                // (faceValueBrl, presentValueBrl, discountAmountBrl, baseRate, spreadRate, settlementCurrency, fxRateApplied, settledAmount)
                PricingResult base = super.price(
                        type,
                        faceValueBrl,
                        baseRate,
                        termMonths,
                        settlementCurrency,
                        fxRateBrlPerUsd);
                BigDecimal effectiveBase = baseRate != null ? baseRate : BASE_RATE;
                BigDecimal spread = type == ReceivableType.DUPLICATA_MERCANTIL
                        ? new BigDecimal("0.015")
                        : new BigDecimal("0.020");
                return new PricingResult(
                        base.faceValueBrl(),
                        base.presentValueBrl(),
                        base.discountAmountBrl(),
                        effectiveBase,
                        spread,
                        base.settlementCurrency(),
                        base.fxRateApplied(),
                        base.settledAmount());
            }
        };

        FxRateProvider fxRateProvider = new FxRateProvider() {
            @Override
            public FxRate registerRate(
                    String baseCurrency,
                    String quoteCurrency,
                    BigDecimal rate,
                    Instant validFrom) {
                Instant effective = validFrom != null ? validFrom : Instant.now();
                return new FxRate(1L, baseCurrency, quoteCurrency, rate, effective, effective);
            }

            @Override
            public FxRate getLatestRate(
                    String baseCurrency,
                    String quoteCurrency,
                    Instant asOf) {
                requestedFxBase = baseCurrency;
                requestedFxQuote = quoteCurrency;
                requestedFxAsOf = asOf;
                Instant effective = asOf != null ? asOf : Instant.now();
                return new FxRate(
                        1L,
                        baseCurrency,
                        quoteCurrency,
                        new BigDecimal("5.4321"),
                        effective,
                        effective);
            }
        };

        useCase = new SettleReceivableUseCase(
                receivableRepositoryStub(),
                settlementRepositoryStub(),
                idempotencyKeyRepositoryStub(),
                pricingEngine,
                fxRateProvider,
                clock);
    }

    @Test
    void shouldSettlePendingReceivableInBrl() {
        ReceivableJpaEntity receivable = saveReceivable(
                10L,
                "Empresa Alpha",
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                3,
                ReceivableStatus.PENDING);

        SettleCommand command = new SettleCommand("idem-brl-1", receivable.getId(), "BRL");

        SettlementResult result = useCase.execute(command);

        assertEquals(receivable.getId(), result.receivableId());
        assertEquals("SETTLED", result.status());
        assertEquals("BRL", result.paymentCurrency());
        assertEquals(new BigDecimal("1.000000"), result.fxRateUsed());
        assertEquals(new BigDecimal("92859.94"), result.presentValueBrl());
        assertEquals(new BigDecimal("7140.06"), result.discountAmountBrl());
        assertEquals(new BigDecimal("92859.94"), result.settledAmount());
        assertEquals(ReceivableStatus.SETTLED, receivablesStore.get(10L).getStatus());
        assertNotNull(idempotencyStore.get("idem-brl-1"));
    }

    @Test
    void shouldSettlePendingReceivableInUsdUsingFxRate() {
        ReceivableJpaEntity receivable = saveReceivable(
                11L,
                "Empresa Beta",
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                3,
                ReceivableStatus.PENDING);

        SettleCommand command = new SettleCommand("idem-usd-1", receivable.getId(), "USD");

        SettlementResult result = useCase.execute(command);

        assertEquals("USD", result.paymentCurrency());
        assertEquals("USD", requestedFxBase);
        assertEquals("BRL", requestedFxQuote);
        assertEquals(clock.instant(), requestedFxAsOf);
        assertEquals(new BigDecimal("5.432100"), result.fxRateUsed());
        assertEquals(new BigDecimal("92859.94"), result.presentValueBrl());
        assertEquals(new BigDecimal("17094.67"), result.settledAmount());
    }

    @Test
    void shouldBeIdempotentForSameKeyAndSamePayload() {
        ReceivableJpaEntity receivable = saveReceivable(
                12L,
                "Empresa Gama",
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("50000.00"),
                2,
                ReceivableStatus.PENDING);

        SettleCommand command = new SettleCommand("idem-same-1", receivable.getId(), "BRL");

        SettlementResult first = useCase.execute(command);
        SettlementResult second = useCase.execute(command);

        assertEquals(first.settlementId(), second.settlementId());
        assertEquals(first.settledAmount(), second.settledAmount());
        assertEquals(1, settlementsByReceivable.size());
    }

    @Test
    void shouldReplayOriginalSettlementWhenRetryArrivesAtLaterInstant() {
        ReceivableJpaEntity receivable = saveReceivable(
                15L,
                "Empresa Zeta",
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                3,
                ReceivableStatus.PENDING);
        SettleCommand command = new SettleCommand("idem-retry-1", receivable.getId(), "USD");

        SettlementResult first = useCase.execute(command);
        clock.advance(Duration.ofSeconds(30)); // retry de rede chega depois
        SettlementResult retry = useCase.execute(command);

        assertEquals(first.settlementId(), retry.settlementId());
        assertEquals(first.settledAt(), retry.settledAt());
        assertEquals(new BigDecimal("17094.67"), retry.settledAmount());
        assertEquals(1, settlementsByReceivable.size());
    }

    @Test
    void shouldRecordServerClockAsSettlementInstant() {
        ReceivableJpaEntity receivable = saveReceivable(
                16L,
                "Empresa Eta",
                ReceivableType.CHEQUE_PRE_DATADO,
                new BigDecimal("25000.00"),
                2,
                ReceivableStatus.PENDING);

        SettlementResult result = useCase.execute(
                new SettleCommand("idem-clock-1", receivable.getId(), "BRL"));

        assertEquals(Instant.parse("2026-12-07T16:00:00Z"), result.settledAt());
        assertEquals(new BigDecimal("23337.77"), result.settledAmount());
    }

    @Test
    void shouldRejectSameIdempotencyKeyWithDifferentPayload() {
        ReceivableJpaEntity receivable = saveReceivable(
                13L,
                "Empresa Delta",
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("50000.00"),
                2,
                ReceivableStatus.PENDING);

        useCase.execute(new SettleCommand("idem-conflict-1", receivable.getId(), "BRL"));

        SettleCommand conflicting = new SettleCommand("idem-conflict-1", receivable.getId(), "USD");
        assertThrows(IllegalStateException.class, () -> useCase.execute(conflicting));
    }

    @Test
    void shouldRejectAlreadySettledReceivableWithNewKey() {
        ReceivableJpaEntity receivable = saveReceivable(
                14L,
                "Empresa Epsilon",
                ReceivableType.CHEQUE_PRE_DATADO,
                new BigDecimal("25000.00"),
                2,
                ReceivableStatus.SETTLED);

        SettleCommand command = new SettleCommand(
                "idem-already-settled",
                receivable.getId(),
                "BRL");

        assertThrows(IllegalStateException.class, () -> useCase.execute(command));
    }

    private ReceivableJpaEntity saveReceivable(
            Long id,
            String assignor,
            ReceivableType type,
            BigDecimal faceValue,
            int termMonths,
            ReceivableStatus status) {
        ReceivableJpaEntity entity = new ReceivableJpaEntity(assignor, type, faceValue, termMonths);
        setField(entity, "id", id);
        if (status == ReceivableStatus.SETTLED) {
            entity.markAsSettled();
        }
        receivablesStore.put(id, entity);
        return entity;
    }

    private ReceivableJpaRepository receivableRepositoryStub() {
        return new ReceivableJpaRepository() {
            @Override
            public Optional<ReceivableJpaEntity> findByIdForUpdate(Long id) {
                return Optional.ofNullable(receivablesStore.get(id));
            }

            @Override
            public List<ReceivableJpaEntity> findByAssignorNameAndStatus(
                    String assignorName, ReceivableStatus status) {
                return receivablesStore.values().stream()
                        .filter(r -> r.getAssignorName().equals(assignorName) && r.getStatus() == status)
                        .toList();
            }

            @Override
            public <S extends ReceivableJpaEntity> S save(S entity) {
                if (entity.getId() == null) {
                    setField(entity, "id", (long) (receivablesStore.size() + 1));
                }
                receivablesStore.put(entity.getId(), entity);
                return entity;
            }

            @Override
            public Optional<ReceivableJpaEntity> findById(Long id) {
                return Optional.ofNullable(receivablesStore.get(id));
            }

            @Override
            public boolean existsById(Long id) {
                return receivablesStore.containsKey(id);
            }

            @Override
            public List<ReceivableJpaEntity> findAll() {
                return List.copyOf(receivablesStore.values());
            }

            @Override
            public List<ReceivableJpaEntity> findAllById(Iterable<Long> longs) {
                throw new UnsupportedOperationException();
            }

            @Override
            public long count() {
                return receivablesStore.size();
            }

            @Override
            public void deleteById(Long id) {
                receivablesStore.remove(id);
            }

            @Override
            public void delete(ReceivableJpaEntity entity) {
                receivablesStore.remove(entity.getId());
            }

            @Override
            public void deleteAllById(Iterable<? extends Long> longs) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAll(Iterable<? extends ReceivableJpaEntity> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAll() {
                receivablesStore.clear();
            }

            @Override
            public void flush() {
            }

            @Override
            public <S extends ReceivableJpaEntity> S saveAndFlush(S entity) {
                return save(entity);
            }

            @Override
            public <S extends ReceivableJpaEntity> List<S> saveAllAndFlush(Iterable<S> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllInBatch(Iterable<ReceivableJpaEntity> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllByIdInBatch(Iterable<Long> longs) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllInBatch() {
                receivablesStore.clear();
            }

            @Override
            public ReceivableJpaEntity getOne(Long id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ReceivableJpaEntity getById(Long id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ReceivableJpaEntity getReferenceById(Long id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity> Optional<S> findOne(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity> List<S> findAll(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity> List<S> findAll(
                    org.springframework.data.domain.Example<S> example,
                    org.springframework.data.domain.Sort sort) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity> org.springframework.data.domain.Page<S> findAll(
                    org.springframework.data.domain.Example<S> example,
                    org.springframework.data.domain.Pageable pageable) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity> long count(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity> boolean exists(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity, R> R findBy(
                    org.springframework.data.domain.Example<S> example,
                    java.util.function.Function<
                            org.springframework.data.repository.query.FluentQuery.FetchableFluentQuery<S>,
                            R>
                            queryFunction) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<ReceivableJpaEntity> findAll(org.springframework.data.domain.Sort sort) {
                throw new UnsupportedOperationException();
            }

            @Override
            public org.springframework.data.domain.Page<ReceivableJpaEntity> findAll(
                    org.springframework.data.domain.Pageable pageable) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends ReceivableJpaEntity> List<S> saveAll(Iterable<S> entities) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private SettlementJpaRepository settlementRepositoryStub() {
        return new SettlementJpaRepository() {
            @Override
            public Optional<SettlementJpaEntity> findByReceivableId(Long receivableId) {
                return Optional.ofNullable(settlementsByReceivable.get(receivableId));
            }

            @Override
            public Optional<SettlementJpaEntity> findByIdempotencyKey(String idempotencyKey) {
                return Optional.ofNullable(settlementsByKey.get(idempotencyKey));
            }

            @Override
            public <S extends SettlementJpaEntity> S save(S entity) {
                if (settlementsByReceivable.containsKey(entity.getReceivableId())) {
                    throw new IllegalStateException("Duplicate settlement for receivable");
                }
                if (settlementsByKey.containsKey(entity.getIdempotencyKey())) {
                    throw new IllegalStateException("Duplicate idempotency key on settlement");
                }
                if (entity.getId() == null) {
                    setField(entity, "id", settlementIdSeq.getAndIncrement());
                }
                settlementsByReceivable.put(entity.getReceivableId(), entity);
                settlementsByKey.put(entity.getIdempotencyKey(), entity);
                return entity;
            }

            @Override
            public Optional<SettlementJpaEntity> findById(Long id) {
                return settlementsByReceivable.values().stream()
                        .filter(s -> s.getId().equals(id))
                        .findFirst();
            }

            @Override
            public boolean existsById(Long id) {
                return findById(id).isPresent();
            }

            @Override
            public List<SettlementJpaEntity> findAll() {
                return List.copyOf(settlementsByReceivable.values());
            }

            @Override
            public List<SettlementJpaEntity> findAllById(Iterable<Long> longs) {
                throw new UnsupportedOperationException();
            }

            @Override
            public long count() {
                return settlementsByReceivable.size();
            }

            @Override
            public void deleteById(Long id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void delete(SettlementJpaEntity entity) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllById(Iterable<? extends Long> longs) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAll(Iterable<? extends SettlementJpaEntity> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAll() {
                settlementsByReceivable.clear();
                settlementsByKey.clear();
            }

            @Override
            public void flush() {
            }

            @Override
            public <S extends SettlementJpaEntity> S saveAndFlush(S entity) {
                return save(entity);
            }

            @Override
            public <S extends SettlementJpaEntity> List<S> saveAllAndFlush(Iterable<S> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllInBatch(Iterable<SettlementJpaEntity> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllByIdInBatch(Iterable<Long> longs) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllInBatch() {
                deleteAll();
            }

            @Override
            public SettlementJpaEntity getOne(Long id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public SettlementJpaEntity getById(Long id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public SettlementJpaEntity getReferenceById(Long id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity> Optional<S> findOne(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity> List<S> findAll(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity> List<S> findAll(
                    org.springframework.data.domain.Example<S> example,
                    org.springframework.data.domain.Sort sort) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity> org.springframework.data.domain.Page<S> findAll(
                    org.springframework.data.domain.Example<S> example,
                    org.springframework.data.domain.Pageable pageable) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity> long count(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity> boolean exists(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity, R> R findBy(
                    org.springframework.data.domain.Example<S> example,
                    java.util.function.Function<
                            org.springframework.data.repository.query.FluentQuery.FetchableFluentQuery<S>,
                            R>
                            queryFunction) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<SettlementJpaEntity> findAll(org.springframework.data.domain.Sort sort) {
                throw new UnsupportedOperationException();
            }

            @Override
            public org.springframework.data.domain.Page<SettlementJpaEntity> findAll(
                    org.springframework.data.domain.Pageable pageable) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends SettlementJpaEntity> List<S> saveAll(Iterable<S> entities) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private IdempotencyKeyJpaRepository idempotencyKeyRepositoryStub() {
        return new IdempotencyKeyJpaRepository() {
            @Override
            public <S extends IdempotencyKeyJpaEntity> S save(S entity) {
                idempotencyStore.put(entity.getIdempotencyKey(), entity);
                return entity;
            }

            @Override
            public Optional<IdempotencyKeyJpaEntity> findById(String key) {
                return Optional.ofNullable(idempotencyStore.get(key));
            }

            @Override
            public boolean existsById(String key) {
                return idempotencyStore.containsKey(key);
            }

            @Override
            public List<IdempotencyKeyJpaEntity> findAll() {
                return List.copyOf(idempotencyStore.values());
            }

            @Override
            public List<IdempotencyKeyJpaEntity> findAllById(Iterable<String> strings) {
                throw new UnsupportedOperationException();
            }

            @Override
            public long count() {
                return idempotencyStore.size();
            }

            @Override
            public void deleteById(String key) {
                idempotencyStore.remove(key);
            }

            @Override
            public void delete(IdempotencyKeyJpaEntity entity) {
                idempotencyStore.remove(entity.getIdempotencyKey());
            }

            @Override
            public void deleteAllById(Iterable<? extends String> strings) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAll(Iterable<? extends IdempotencyKeyJpaEntity> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAll() {
                idempotencyStore.clear();
            }

            @Override
            public void flush() {
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> S saveAndFlush(S entity) {
                return save(entity);
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> List<S> saveAllAndFlush(
                    Iterable<S> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllInBatch(Iterable<IdempotencyKeyJpaEntity> entities) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllByIdInBatch(Iterable<String> strings) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void deleteAllInBatch() {
                idempotencyStore.clear();
            }

            @Override
            public IdempotencyKeyJpaEntity getOne(String id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public IdempotencyKeyJpaEntity getById(String id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public IdempotencyKeyJpaEntity getReferenceById(String id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> Optional<S> findOne(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> List<S> findAll(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> List<S> findAll(
                    org.springframework.data.domain.Example<S> example,
                    org.springframework.data.domain.Sort sort) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> org.springframework.data.domain.Page<S> findAll(
                    org.springframework.data.domain.Example<S> example,
                    org.springframework.data.domain.Pageable pageable) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> long count(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> boolean exists(
                    org.springframework.data.domain.Example<S> example) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity, R> R findBy(
                    org.springframework.data.domain.Example<S> example,
                    java.util.function.Function<
                            org.springframework.data.repository.query.FluentQuery.FetchableFluentQuery<S>,
                            R>
                            queryFunction) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<IdempotencyKeyJpaEntity> findAll(org.springframework.data.domain.Sort sort) {
                throw new UnsupportedOperationException();
            }

            @Override
            public org.springframework.data.domain.Page<IdempotencyKeyJpaEntity> findAll(
                    org.springframework.data.domain.Pageable pageable) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <S extends IdempotencyKeyJpaEntity> List<S> saveAll(Iterable<S> entities) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static void setField(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to set field " + fieldName, e);
        }
    }
}