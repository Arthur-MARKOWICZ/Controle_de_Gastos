package br.com.controlegastos.business.domain;

import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.shared.money.MoneyJpaConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Faturamento do negócio; não é renda pessoal (ADR-0048). Remoção lógica. */
@Entity
@Table(name = "business_revenue")
public class BusinessRevenue {

    private static final int MAX_DESCRIPTION = 120;

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Convert(converter = MoneyJpaConverter.class)
    @Column(nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money amount;

    @Column(nullable = false, length = MAX_DESCRIPTION)
    private String description;

    @Column(name = "received_on", nullable = false)
    private LocalDate receivedOn;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "removed_at")
    private Instant removedAt;

    protected BusinessRevenue() {
    }

    public BusinessRevenue(UUID ownerId, Money amount, String description, LocalDate receivedOn, Instant now) {
        if (amount.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O valor deve ser positivo");
        }
        String trimmed = description == null ? "" : description.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_DESCRIPTION) {
            throw new IllegalArgumentException("A descrição deve ter entre 1 e 120 caracteres");
        }
        this.id = UUID.randomUUID();
        this.ownerId = Objects.requireNonNull(ownerId);
        this.amount = amount;
        this.description = trimmed;
        this.receivedOn = Objects.requireNonNull(receivedOn);
        this.createdAt = Objects.requireNonNull(now);
    }

    public void remove(Instant now) {
        this.removedAt = Objects.requireNonNull(now);
    }

    public UUID id() { return id; }
    public Money amount() { return amount; }
    public String description() { return description; }
    public LocalDate receivedOn() { return receivedOn; }
}
