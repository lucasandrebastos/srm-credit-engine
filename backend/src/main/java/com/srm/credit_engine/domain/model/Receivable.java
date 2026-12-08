package com.srm.credit_engine.domain.model;

import com.srm.credit_engine.domain.exception.ReceivableAlreadySettledException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Recebível cedido ao fundo. O valor de face é sempre em BRL (o título é emitido no Brasil);
 * apenas a moeda de pagamento da liquidação varia.
 *
 * <p>{@code version} é o controle de concorrência otimista: quem persiste o recebível deve rejeitar
 * a gravação se a versão mudou desde a leitura.
 */
public class Receivable {

    private final Long id;
    private final String assignorName;
    private final ReceivableType type;
    private final BigDecimal faceValueBrl;
    private final LocalDate dueDate;
    private ReceivableStatus status;
    private final Long version;
    private final Instant createdAt;

    private Receivable(
            Long id,
            String assignorName,
            ReceivableType type,
            BigDecimal faceValueBrl,
            LocalDate dueDate,
            ReceivableStatus status,
            Long version,
            Instant createdAt) {
        this.id = id;
        this.assignorName = assignorName;
        this.type = type;
        this.faceValueBrl = faceValueBrl;
        this.dueDate = dueDate;
        this.status = status;
        this.version = version;
        this.createdAt = createdAt;
    }

    /** Novo recebível, ainda não persistido: id, versão e data de criação são atribuídos ao gravar. */
    public static Receivable register(
            String assignorName, ReceivableType type, BigDecimal faceValueBrl, LocalDate dueDate) {
        if (assignorName == null || assignorName.isBlank()) {
            throw new IllegalArgumentException("assignorName is required");
        }
        if (type == null) {
            throw new IllegalArgumentException("type is required");
        }
        if (faceValueBrl == null || faceValueBrl.signum() <= 0) {
            throw new IllegalArgumentException("faceValue must be greater than zero");
        }
        // dueDate depende do relógio (prazo mínimo): validado por TermCalculator em quem cadastra.
        return new Receivable(
                null, assignorName.trim(), type, faceValueBrl, dueDate, ReceivableStatus.PENDING, null, null);
    }

    /** Reconstrói um recebível já persistido; os dados vêm do armazenamento e não são revalidados. */
    public static Receivable restore(
            Long id,
            String assignorName,
            ReceivableType type,
            BigDecimal faceValueBrl,
            LocalDate dueDate,
            ReceivableStatus status,
            Long version,
            Instant createdAt) {
        return new Receivable(
                Objects.requireNonNull(id, "id is required"),
                assignorName,
                type,
                faceValueBrl,
                dueDate,
                Objects.requireNonNull(status, "status is required"),
                version,
                createdAt);
    }

    /** Um recebível só é liquidado uma vez. */
    public void settle() {
        if (status == ReceivableStatus.SETTLED) {
            throw new ReceivableAlreadySettledException(id);
        }
        status = ReceivableStatus.SETTLED;
    }

    public Long getId() {
        return id;
    }

    public String getAssignorName() {
        return assignorName;
    }

    public ReceivableType getType() {
        return type;
    }

    public BigDecimal getFaceValueBrl() {
        return faceValueBrl;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public ReceivableStatus getStatus() {
        return status;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
