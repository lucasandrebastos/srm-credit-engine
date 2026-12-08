package com.srm.credit_engine.application.dto;

import com.srm.credit_engine.domain.model.Settlement;

public record SettlementOutcome(SettlementResult settlement, boolean created) {

    public static SettlementOutcome created(Settlement settlement) {
        return new SettlementOutcome(SettlementResult.from(settlement), true);
    }

    public static SettlementOutcome replayed(Settlement settlement) {
        return new SettlementOutcome(SettlementResult.from(settlement), false);
    }
}
