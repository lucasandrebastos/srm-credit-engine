package com.srm.credit_engine.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.application.SettleReceivableUseCase.SettleCommand;
import com.srm.credit_engine.application.SettlementQueryService.StatementPage;
import com.srm.credit_engine.application.SettlementQueryService.StatementQuery;
import com.srm.credit_engine.domain.fx.FxRateProvider;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
import com.srm.credit_engine.infrastructure.persistence.SettlementStatementRepository.StatementEntry;
import com.srm.credit_engine.support.IntegrationTestConfig;
import com.srm.credit_engine.support.MutableClock;
import com.srm.credit_engine.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Extrato contra PostgreSQL real (SQL nativo + índices da V3). O banco é compartilhado entre classes
 * e append-only: cada teste marca seus cedentes com um tag único e filtra por ele.
 */
class SettlementStatementIntegrationTest extends PostgresIntegrationTest {

    private static final LocalDate DUE_DATE = LocalDate.parse("2027-06-01");
    private static final AtomicLong FX_SEQUENCE = new AtomicLong();

    @Autowired
    private SettlementQueryService queryService;
    @Autowired
    private SettleReceivableUseCase settleUseCase;
    @Autowired
    private ReceivableJpaRepository receivableRepository;
    @Autowired
    private FxRateProvider fxRateProvider;
    @Autowired
    private MutableClock clock;

    private String tag;

    @BeforeEach
    void setUp() {
        tag = "Stmt-" + UUID.randomUUID();
        // Mais antiga que as taxas das outras classes, para não mudar a "vigente" que elas conferem.
        fxRateProvider.registerRate("USD", "BRL", new BigDecimal("5.4321"),
                IntegrationTestConfig.BASE_INSTANT.minus(Duration.ofDays(60))
                        .plusMillis(FX_SEQUENCE.incrementAndGet()));
    }

    @Test
    void filtersByAssignorIgnoringCaseAndOrdersNewestFirst() {
        Long older = settleAt("2026-12-01T15:00:00Z", tag + " Alfa", "BRL");
        settleAt("2026-12-03T15:00:00Z", tag + " Beta", "BRL");
        Long newer = settleAt("2026-12-02T15:00:00Z", tag + " alfa filial", "BRL");

        StatementPage page = queryService.statement(query(null, null, (tag + " ALFA").toUpperCase(), null, 0, 20));

        assertThat(page.content()).extracting(StatementEntry::settlementId).containsExactly(newer, older);
        assertThat(page.totalElements()).isEqualTo(2);
        StatementEntry entry = page.content().get(1);
        assertThat(entry.assignorName()).isEqualTo(tag + " Alfa");
        assertThat(entry.receivableType()).isEqualTo(ReceivableType.DUPLICATA_MERCANTIL);
        assertThat(entry.faceValue()).isEqualTo(new BigDecimal("100000.00"));
        assertThat(entry.dueDate()).isEqualTo(DUE_DATE);
        assertThat(entry.settledAt()).isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
    }

    @Test
    void periodUsesSaoPauloCalendarDaysWithInclusiveEnd() {
        settleAt("2026-12-07T02:30:00Z", tag + " A", "BRL");             // 06/12 23:30 em SP
        Long lateEvening = settleAt("2026-12-08T02:30:00Z", tag + " B", "BRL"); // 07/12 23:30 em SP
        settleAt("2026-12-08T03:30:00Z", tag + " C", "BRL");             // 08/12 00:30 em SP

        LocalDate day = LocalDate.parse("2026-12-07");
        StatementPage page = queryService.statement(query(day, day, tag, null, 0, 20));

        assertThat(page.content()).extracting(StatementEntry::settlementId).containsExactly(lateEvening);
    }

    @Test
    void combinesCurrencyAndPeriodFilters() {
        settleAt("2026-12-04T15:00:00Z", tag + " A", "BRL");
        Long usd = settleAt("2026-12-04T16:00:00Z", tag + " B", "USD");
        settleAt("2026-12-05T15:00:00Z", tag + " C", "USD");

        LocalDate day = LocalDate.parse("2026-12-04");
        StatementPage page = queryService.statement(query(day, day, tag, "usd", 0, 20));

        assertThat(page.content()).extracting(StatementEntry::settlementId).containsExactly(usd);
        // 04/12 → 01/06: ceil = 6 meses; 100000 / 1.025^6 = 86229.69 BRL / 5.4321 = 15874.10 USD
        assertThat(page.content().getFirst().settledAmount()).isEqualTo(new BigDecimal("15874.10"));
        assertThat(page.content().getFirst().fxRateUsed()).isEqualTo(new BigDecimal("5.432100"));
    }

    @Test
    void paginatesWithoutOverlapAndReportsTotals() {
        Long first = settleAt("2026-12-01T15:00:00Z", tag + " A", "BRL");
        Long second = settleAt("2026-12-02T15:00:00Z", tag + " B", "BRL");
        Long third = settleAt("2026-12-03T15:00:00Z", tag + " C", "BRL");

        StatementPage page0 = queryService.statement(query(null, null, tag, null, 0, 2));
        StatementPage page1 = queryService.statement(query(null, null, tag, null, 1, 2));
        StatementPage beyond = queryService.statement(query(null, null, tag, null, 5, 2));

        assertThat(page0.content()).extracting(StatementEntry::settlementId).containsExactly(third, second);
        assertThat(page1.content()).extracting(StatementEntry::settlementId).containsExactly(first);
        assertThat(page0.totalElements()).isEqualTo(3);
        assertThat(page0.totalPages()).isEqualTo(2);
        assertThat(beyond.content()).isEmpty();
        assertThat(beyond.totalElements()).isEqualTo(3);
    }

    @Test
    void treatsLikeWildcardsInAssignorAsLiteralText() {
        settleAt("2026-12-01T15:00:00Z", tag + " Alfa", "BRL");
        Long promo = settleAt("2026-12-02T15:00:00Z", tag + " 50%_Off", "BRL");

        // Sem escape, "<tag>%" casaria com todos os cedentes do tag.
        assertThat(queryService.statement(query(null, null, tag + "%", null, 0, 20)).content()).isEmpty();
        assertThat(queryService.statement(query(null, null, tag + " 50%_off", null, 0, 20)).content())
                .extracting(StatementEntry::settlementId)
                .containsExactly(promo);
    }

    @Test
    void rejectsInvalidQueries() {
        LocalDate day = LocalDate.parse("2026-12-07");
        assertInvalid(query(day, day.minusDays(1), null, null, 0, 20), "from must not be after to");
        assertInvalid(query(null, null, null, "EUR", 0, 20), "currency must be BRL or USD");
        assertInvalid(query(null, null, null, null, -1, 20), "page must be zero or greater");
        assertInvalid(query(null, null, null, null, 0, 0), "size must be between 1 and 100");
        assertInvalid(query(null, null, null, null, 0, 101), "size must be between 1 and 100");
    }

    private void assertInvalid(StatementQuery query, String message) {
        assertThatThrownBy(() -> queryService.statement(query))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }

    private static StatementQuery query(
            LocalDate from, LocalDate to, String assignor, String currency, int page, int size) {
        return new StatementQuery(from, to, assignor, currency, page, size);
    }

    private Long settleAt(String instant, String assignorName, String currency) {
        clock.setInstant(Instant.parse(instant));
        ReceivableJpaEntity receivable = receivableRepository.save(new ReceivableJpaEntity(
                assignorName, ReceivableType.DUPLICATA_MERCANTIL, new BigDecimal("100000.00"), DUE_DATE));
        return settleUseCase.execute(new SettleCommand(UUID.randomUUID().toString(), receivable.getId(), currency))
                .settlement()
                .settlementId();
    }
}
