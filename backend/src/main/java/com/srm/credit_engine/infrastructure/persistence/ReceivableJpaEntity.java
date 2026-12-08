package com.srm.credit_engine.infrastructure.persistence;

import com.srm.credit_engine.domain.model.Receivable;
import com.srm.credit_engine.domain.model.ReceivableStatus;
import com.srm.credit_engine.domain.model.ReceivableType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "receivables")
public class ReceivableJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "assignor_name", nullable = false, length = 160)
    private String assignorName;

    @Enumerated(EnumType.STRING)
    @Column(name = "receivable_type", nullable = false, length = 40)
    private ReceivableType receivableType;

    @Column(name = "face_value", nullable = false, precision = 19, scale = 2)
    private BigDecimal faceValue;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReceivableStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ReceivableJpaEntity() {
    }

    public ReceivableJpaEntity(
            String assignorName,
            ReceivableType receivableType,
            BigDecimal faceValue,
            LocalDate dueDate) {
        this.assignorName = assignorName;
        this.receivableType = receivableType;
        this.faceValue = faceValue;
        this.dueDate = dueDate;
        this.status = ReceivableStatus.PENDING;
    }

    @PrePersist
    void prePersist() {
        if (this.status == null) {
            this.status = ReceivableStatus.PENDING;
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    static ReceivableJpaEntity fromNew(Receivable receivable) {
        return new ReceivableJpaEntity(
                receivable.getAssignorName(),
                receivable.getType(),
                receivable.getFaceValueBrl(),
                receivable.getDueDate());
    }

    Receivable toDomain() {
        return Receivable.restore(
                id, assignorName, receivableType, faceValue, dueDate, status, version, createdAt);
    }

    /** A regra de transição de status é do domínio ({@link Receivable#settle()}); aqui só se copia o estado. */
    void updateStatus(ReceivableStatus newStatus) {
        this.status = newStatus;
    }

    public Long getId() {
        return id;
    }

    public String getAssignorName() {
        return assignorName;
    }

    public ReceivableType getReceivableType() {
        return receivableType;
    }

    public BigDecimal getFaceValue() {
        return faceValue;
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