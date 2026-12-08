package com.srm.credit_engine.application;

import com.srm.credit_engine.application.port.out.SettlementRepository;
import com.srm.credit_engine.application.port.out.SettlementStatementReader;
import com.srm.credit_engine.application.port.out.StatementCriteria;
import com.srm.credit_engine.application.port.out.StatementEntry;
import com.srm.credit_engine.domain.pricing.TermCalculator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leitura de liquidações registradas (somente consulta; liquidações são imutáveis). */
@Service
public class SettlementQueryService {

    public static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> CURRENCIES = Set.of("BRL", "USD");

    private final SettlementRepository repository;
    private final SettlementStatementReader statementReader;

    public SettlementQueryService(
            SettlementRepository repository, SettlementStatementReader statementReader) {
        this.repository = Objects.requireNonNull(repository);
        this.statementReader = Objects.requireNonNull(statementReader);
    }

    /**
     * Filtros do extrato; null = sem filtro. from/to são datas de calendário em America/Sao_Paulo
     * (como o operador enxerga a operação), ambas inclusivas.
     */
    public record StatementQuery(
            LocalDate from,
            LocalDate to,
            String assignor,
            String paymentCurrency,
            int page,
            int size) {
    }

    public record StatementPage(
            List<StatementEntry> content,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }

    @Transactional(readOnly = true)
    public SettlementResult get(Long id) {
        return repository.findById(id)
                .map(SettlementResult::from)
                .orElseThrow(() -> new NoSuchElementException("Settlement not found: " + id));
    }

    @Transactional(readOnly = true)
    public StatementPage statement(StatementQuery query) {
        Objects.requireNonNull(query, "query is required");
        if (query.page() < 0) {
            throw new IllegalArgumentException("page must be zero or greater");
        }
        if (query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (query.from() != null && query.to() != null && query.from().isAfter(query.to())) {
            throw new IllegalArgumentException("from must not be after to");
        }

        StatementCriteria criteria = new StatementCriteria(
                startOfDay(query.from()),
                // "to" inclusivo vira limite exclusivo no início do dia seguinte: inclui 23:59:59.999...
                query.to() == null ? null : startOfDay(query.to().plusDays(1)),
                normalizeAssignor(query.assignor()),
                normalizeCurrency(query.paymentCurrency()));

        // Em READ COMMITTED, count e página são snapshots distintos. Como liquidações são append-only,
        // a única divergência possível é uma liquidação nova entre as duas leituras: aceitável num extrato.
        long total = statementReader.count(criteria);
        List<StatementEntry> content = total == 0
                ? List.of()
                : statementReader.find(criteria, (long) query.page() * query.size(), query.size());
        int totalPages = (int) ((total + query.size() - 1) / query.size());
        return new StatementPage(content, query.page(), query.size(), total, totalPages);
    }

    private static Instant startOfDay(LocalDate date) {
        return date == null ? null : date.atStartOfDay(TermCalculator.BUSINESS_ZONE).toInstant();
    }

    private static String normalizeAssignor(String assignor) {
        return assignor == null || assignor.isBlank() ? null : assignor.trim();
    }

    private static String normalizeCurrency(String currency) {
        if (currency == null || currency.isBlank()) {
            return null;
        }
        String normalized = currency.trim().toUpperCase(Locale.ROOT);
        if (!CURRENCIES.contains(normalized)) {
            throw new IllegalArgumentException("currency must be BRL or USD");
        }
        return normalized;
    }
}
