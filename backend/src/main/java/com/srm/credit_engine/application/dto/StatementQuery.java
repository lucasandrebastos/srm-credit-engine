package com.srm.credit_engine.application.dto;

import java.time.LocalDate;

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
