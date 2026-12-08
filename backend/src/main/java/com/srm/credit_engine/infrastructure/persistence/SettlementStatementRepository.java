package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.domain.model.ReceivableType;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Extrato de liquidações em SQL nativo: leitura analítica (join + filtros + paginação) fica fora do
 * ORM. O WHERE só recebe os filtros informados, para o PostgreSQL planejar com os índices da V3
 * (o padrão "(:x IS NULL OR ...)" leva a plano genérico). Todo valor entra como parâmetro com bind.
 */
@Repository
public class SettlementStatementRepository {

    private static final String FROM_CLAUSE = """
            FROM settlements s
            JOIN receivables r ON r.id = s.receivable_id
            """;

    private static final String SELECT_COLUMNS = """
            SELECT s.id, s.receivable_id, r.assignor_name, r.receivable_type, r.face_value, r.due_date,
                   s.payment_currency, s.term_months, s.base_rate, s.spread_rate, s.fx_rate_used,
                   s.present_value_brl, s.discount_amount_brl, s.settled_amount, s.settled_at
            """;

    private final JdbcClient jdbc;

    public SettlementStatementRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Filtros já normalizados; null = sem filtro. O período é meio-aberto [fromInclusive, toExclusive).
     * assignorContains é buscado sem diferenciar maiúsculas, com curingas escapados.
     */
    public record StatementCriteria(
            Instant fromInclusive,
            Instant toExclusive,
            String assignorContains,
            String paymentCurrency) {
    }

    public record StatementEntry(
            Long settlementId,
            Long receivableId,
            String assignorName,
            ReceivableType receivableType,
            BigDecimal faceValue,
            LocalDate dueDate,
            String paymentCurrency,
            int termMonths,
            BigDecimal baseRate,
            BigDecimal spreadRate,
            BigDecimal fxRateUsed,
            BigDecimal presentValueBrl,
            BigDecimal discountAmountBrl,
            BigDecimal settledAmount,
            Instant settledAt) {
    }

    public List<StatementEntry> find(StatementCriteria criteria, long offset, int limit) {
        Where where = Where.of(criteria);
        String sql = SELECT_COLUMNS + FROM_CLAUSE + where.sql()
                + " ORDER BY s.settled_at DESC, s.id DESC LIMIT :limit OFFSET :offset";
        return jdbc.sql(sql)
                .params(where.params())
                .param("limit", limit)
                .param("offset", offset)
                .query(SettlementStatementRepository::toEntry)
                .list();
    }

    public long count(StatementCriteria criteria) {
        Where where = Where.of(criteria);
        return jdbc.sql("SELECT COUNT(*) " + FROM_CLAUSE + where.sql())
                .params(where.params())
                .query(Long.class)
                .single();
    }

    private record Where(String sql, Map<String, Object> params) {

        static Where of(StatementCriteria criteria) {
            List<String> conditions = new ArrayList<>();
            Map<String, Object> params = new LinkedHashMap<>();
            if (criteria.fromInclusive() != null) {
                conditions.add("s.settled_at >= :from");
                params.put("from", toTimestamptz(criteria.fromInclusive()));
            }
            if (criteria.toExclusive() != null) {
                conditions.add("s.settled_at < :to");
                params.put("to", toTimestamptz(criteria.toExclusive()));
            }
            if (criteria.paymentCurrency() != null) {
                conditions.add("s.payment_currency = :currency");
                params.put("currency", criteria.paymentCurrency());
            }
            if (criteria.assignorContains() != null) {
                conditions.add("r.assignor_name ILIKE :assignor ESCAPE '\\'");
                params.put("assignor", "%" + escapeLike(criteria.assignorContains()) + "%");
            }
            String sql = conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions);
            return new Where(sql, params);
        }

        /** O texto do usuário é literal: "%" e "_" não podem virar curinga. */
        private static String escapeLike(String value) {
            return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        }

        /** O driver do PostgreSQL mapeia OffsetDateTime para timestamptz sem depender do fuso da JVM. */
        private static OffsetDateTime toTimestamptz(Instant instant) {
            return instant.atOffset(ZoneOffset.UTC);
        }
    }

    private static StatementEntry toEntry(ResultSet rs, int rowNum) throws SQLException {
        return new StatementEntry(
                rs.getLong("id"),
                rs.getLong("receivable_id"),
                rs.getString("assignor_name"),
                ReceivableType.valueOf(rs.getString("receivable_type")),
                rs.getBigDecimal("face_value"),
                rs.getObject("due_date", LocalDate.class),
                rs.getString("payment_currency"),
                rs.getInt("term_months"),
                rs.getBigDecimal("base_rate"),
                rs.getBigDecimal("spread_rate"),
                rs.getBigDecimal("fx_rate_used"),
                rs.getBigDecimal("present_value_brl"),
                rs.getBigDecimal("discount_amount_brl"),
                rs.getBigDecimal("settled_amount"),
                rs.getObject("settled_at", OffsetDateTime.class).toInstant());
    }
}
