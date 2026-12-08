package com.srm.credit_engine.application.port.out;

import java.util.List;

public interface SettlementStatementReader {

    List<StatementEntry> find(StatementCriteria criteria, long offset, int limit);

    long count(StatementCriteria criteria);
}
