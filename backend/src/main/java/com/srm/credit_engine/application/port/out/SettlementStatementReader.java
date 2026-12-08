package com.srm.credit_engine.application.port.out;

import java.util.List;

/** Porta de leitura do extrato de liquidações (consulta analítica, sem passar pelo modelo de domínio). */
public interface SettlementStatementReader {

    /** Página do extrato, da liquidação mais recente para a mais antiga. */
    List<StatementEntry> find(StatementCriteria criteria, long offset, int limit);

    long count(StatementCriteria criteria);
}
