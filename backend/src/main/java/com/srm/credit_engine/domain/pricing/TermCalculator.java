package com.srm.credit_engine.domain.pricing;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Converte a data de vencimento no prazo em meses inteiros usado pela fórmula (SPEC §1.1).
 *
 * <p>Regra: meses de calendário entre a data da operação e o vencimento, arredondando para cima
 * (mês iniciado conta como mês cheio). É conservadora para o fundo, que é quem compra o risco.
 * Simplificação deliberada: a prática de mercado é pro rata (DC/30 ou DU/252), ver DECISIONS.md.
 */
public final class TermCalculator {

    /** A data da operação é a do calendário da mesa, não a de UTC. */
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private TermCalculator() {
    }

    public static int termInMonths(Instant operationInstant, LocalDate dueDate) {
        Objects.requireNonNull(operationInstant, "operationInstant is required");
        if (dueDate == null) {
            throw new IllegalArgumentException("dueDate is required");
        }

        LocalDate operationDate = LocalDate.ofInstant(operationInstant, BUSINESS_ZONE);
        if (!dueDate.isAfter(operationDate)) {
            throw new IllegalArgumentException(
                    "dueDate must be after the operation date (" + operationDate + ")");
        }

        long fullMonths = ChronoUnit.MONTHS.between(operationDate, dueDate);
        boolean hasPartialMonth = operationDate.plusMonths(fullMonths).isBefore(dueDate);
        return Math.toIntExact(hasPartialMonth ? fullMonths + 1 : fullMonths);
    }
}
