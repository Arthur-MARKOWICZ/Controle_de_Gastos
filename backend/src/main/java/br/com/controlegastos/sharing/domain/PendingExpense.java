package br.com.controlegastos.sharing.domain;

import br.com.controlegastos.shared.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Gasto de participante aguardando decisão do proprietário; só vira lançamento ao ser aprovado (ADR-0041). */
@Entity
@Table(name = "pending_expense")
public class PendingExpense {

    @Id
    private UUID id;

    @Column(name = "envelope_id", nullable = false)
    private UUID envelopeId;

    @Column(name = "requester_id", nullable = false)
    private UUID requesterId;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money amount;

    @Column(length = 140)
    private String description;

    @Column(name = "occurred_at", nullable = false)
    private LocalDate occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private PendingStatus status;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "ledger_entry_id")
    private UUID ledgerEntryId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected PendingExpense() {
    }

    public PendingExpense(UUID envelopeId, UUID requesterId, Money amount, String description, LocalDate occurredAt,
                          Instant now) {
        this.id = UUID.randomUUID();
        this.envelopeId = Objects.requireNonNull(envelopeId);
        this.requesterId = Objects.requireNonNull(requesterId);
        this.amount = Objects.requireNonNull(amount);
        this.description = description;
        this.occurredAt = Objects.requireNonNull(occurredAt);
        this.status = PendingStatus.PENDING;
        this.createdAt = Objects.requireNonNull(now);
    }

    public boolean isPending() {
        return status == PendingStatus.PENDING;
    }

    public void approve(UUID ownerId, UUID ledgerEntryId, Instant now) {
        decide(PendingStatus.APPROVED, ownerId, now);
        this.ledgerEntryId = Objects.requireNonNull(ledgerEntryId);
    }

    public void reject(UUID ownerId, Instant now) {
        decide(PendingStatus.REJECTED, ownerId, now);
    }

    private void decide(PendingStatus decision, UUID ownerId, Instant now) {
        if (!isPending()) {
            throw new IllegalStateException("O gasto já foi decidido");
        }
        this.status = decision;
        this.decidedBy = Objects.requireNonNull(ownerId);
        this.decidedAt = Objects.requireNonNull(now);
    }

    public UUID id() { return id; }
    public UUID envelopeId() { return envelopeId; }
    public UUID requesterId() { return requesterId; }
    public Money amount() { return amount; }
    public String description() { return description; }
    public LocalDate occurredAt() { return occurredAt; }
    public PendingStatus status() { return status; }
    public UUID ledgerEntryId() { return ledgerEntryId; }
    public Instant createdAt() { return createdAt; }
}
