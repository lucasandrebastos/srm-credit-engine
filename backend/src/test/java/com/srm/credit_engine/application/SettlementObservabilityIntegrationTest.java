package com.srm.credit_engine.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.srm.credit_engine.application.SettleReceivableUseCase.SettleCommand;
import com.srm.credit_engine.domain.model.ReceivableType;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaEntity;
import com.srm.credit_engine.infrastructure.persistence.ReceivableJpaRepository;
import com.srm.credit_engine.support.IntegrationTestConfig;
import com.srm.credit_engine.support.MutableClock;
import com.srm.credit_engine.support.PostgresIntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Métrica de negócio e log estruturado da liquidação. O registry é compartilhado entre classes,
 * então as asserções são sobre o incremento, não sobre o valor absoluto.
 */
@ExtendWith(OutputCaptureExtension.class)
class SettlementObservabilityIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private SettleReceivableUseCase useCase;
    @Autowired
    private ReceivableJpaRepository receivableRepository;
    @Autowired
    private MeterRegistry meterRegistry;
    @Autowired
    private MutableClock clock;

    @BeforeEach
    void setUp() {
        clock.setInstant(IntegrationTestConfig.BASE_INSTANT);
    }

    @Test
    void countsEveryOutcomeOfTheSettlementFlow() {
        long receivableId = pendingReceivable();
        String key = UUID.randomUUID().toString();
        long created = count("created", "BRL");
        long replayed = count("replayed", "BRL");
        long alreadySettled = count("already_settled", "BRL");
        long keyReused = count("key_reused", "USD");
        long rejected = count("rejected", "other");

        useCase.execute(new SettleCommand(key, receivableId, "BRL"));
        useCase.execute(new SettleCommand(key, receivableId, "BRL"));
        assertThatThrownBy(() -> useCase.execute(new SettleCommand(UUID.randomUUID().toString(), receivableId, "BRL")));
        assertThatThrownBy(() -> useCase.execute(new SettleCommand(key, receivableId, "USD")));
        // moeda livre do cliente não vira série nova: cai em "other"
        assertThatThrownBy(() -> useCase.execute(new SettleCommand(UUID.randomUUID().toString(), receivableId, "XYZ")));

        assertThat(count("created", "BRL")).isEqualTo(created + 1);
        assertThat(count("replayed", "BRL")).isEqualTo(replayed + 1);
        assertThat(count("already_settled", "BRL")).isEqualTo(alreadySettled + 1);
        assertThat(count("key_reused", "USD")).isEqualTo(keyReused + 1);
        assertThat(count("rejected", "other")).isEqualTo(rejected + 1);
        assertThat(meterRegistry.find("credit.settlement").tag("currency", "XYZ").timer()).isNull();
    }

    @Test
    void settlementCreatedIsLoggedAsStructuredJson(CapturedOutput output) {
        long settlementId = useCase.execute(
                        new SettleCommand(UUID.randomUUID().toString(), pendingReceivable(), "BRL"))
                .settlement()
                .settlementId();

        String line = output.getOut().lines()
                .filter(l -> l.contains("Settlement created") && l.contains("\"settlementId\":" + settlementId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no structured 'Settlement created' line in:\n" + output));
        assertThat(line).startsWith("{").endsWith("}");
        assertThat(line).contains(
                "\"log\":{\"level\":\"INFO\"",
                "\"service\":{\"name\":\"srm-credit-engine\"}",
                "\"receivableId\":",
                "\"settledAmount\":\"92859.94\"");
    }

    private long count(String outcome, String currency) {
        Timer timer = meterRegistry.find("credit.settlement")
                .tag("outcome", outcome)
                .tag("currency", currency)
                .timer();
        return timer == null ? 0 : timer.count();
    }

    private long pendingReceivable() {
        return receivableRepository.save(new ReceivableJpaEntity(
                        "Cedente " + UUID.randomUUID(),
                        ReceivableType.DUPLICATA_MERCANTIL,
                        new BigDecimal("100000.00"),
                        LocalDate.parse("2027-03-07")))
                .getId();
    }
}
