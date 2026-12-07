package com.srm.credit_engine.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.application.SettleReceivableUseCase;
import com.srm.credit_engine.application.SettleReceivableUseCase.SettleCommand;
import com.srm.credit_engine.application.SettleReceivableUseCase.SettlementResult;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.support.PostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Garantias do schema que valem mesmo fora da aplicação (SQL direto, script manual, outro serviço):
 * liquidação é append-only e o câmbio registrado é coerente com a moeda de pagamento.
 */
class SettlementImmutabilityIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private SettleReceivableUseCase settleUseCase;
    @Autowired
    private ReceivableJpaRepository receivableRepository;
    @Autowired
    private JdbcClient jdbc;

    private SettlementResult settlement;

    @BeforeEach
    void settleOneReceivable() {
        ReceivableJpaEntity receivable = receivableRepository.save(new ReceivableJpaEntity(
                "Cedente " + UUID.randomUUID(),
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                LocalDate.parse("2027-03-07")));
        settlement = settleUseCase.execute(
                new SettleCommand(UUID.randomUUID().toString(), receivable.getId(), "BRL"));
    }

    @Test
    void shouldRejectUpdateOfARecordedSettlement() {
        assertThatThrownBy(() -> jdbc.sql("UPDATE settlements SET settled_amount = 1 WHERE id = ?")
                .param(settlement.settlementId())
                .update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("append-only");

        BigDecimal stored = jdbc.sql("SELECT settled_amount FROM settlements WHERE id = ?")
                .param(settlement.settlementId())
                .query(BigDecimal.class)
                .single();
        assertThat(stored).isEqualTo(new BigDecimal("92859.94"));
    }

    @Test
    void shouldRejectDeleteOfARecordedSettlement() {
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM settlements WHERE id = ?")
                .param(settlement.settlementId())
                .update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void shouldRejectUsdSettlementWithoutRegisteredFxRate() {
        Long receivableId = receivableRepository.save(new ReceivableJpaEntity(
                "Cedente " + UUID.randomUUID(),
                ReceivableType.DUPLICATA_MERCANTIL,
                new BigDecimal("100000.00"),
                LocalDate.parse("2027-03-07"))).getId();

        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO settlements (receivable_id, payment_currency, term_months, base_rate,
                            spread_rate, fx_rate_id, fx_rate_used, present_value_brl, discount_amount_brl,
                            settled_amount, idempotency_key, request_hash, settled_at)
                        VALUES (?, 'USD', 3, 0.01, 0.015, NULL, 5.4321, 92859.94, 7140.06,
                            17094.67, ?, 'hash', now())
                        """)
                .param(receivableId)
                .param(UUID.randomUUID().toString())
                .update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_settlements_fx_matches_currency");
    }
}
