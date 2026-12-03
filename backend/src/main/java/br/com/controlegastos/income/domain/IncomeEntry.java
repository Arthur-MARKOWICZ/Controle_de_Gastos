package br.com.controlegastos.income.domain;

import br.com.controlegastos.shared.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;
import java.util.UUID;

/** Renda extra avulsa: vale só na competência (mês da data), sem carry-forward (ADR-0038). */
@Entity
@Table(name = "income_entry")
public class IncomeEntry {

    public static final int MAX_DESCRIPTION = 120;

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money amount;

    @Column(nullable = false, length = MAX_DESCRIPTION)
    private String description;

    @Column(name = "occurred_on", nullable = false)
    private LocalDate occurredOn;

    @Column(nullable = false)
    private LocalDate competence;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected IncomeEntry() {
    }

    private IncomeEntry(UUID ownerId, Money amount, String description, LocalDate occurredOn, Instant now) {
        Objects.requireNonNull(amount, "O valor é obrigatório");
        if (amount.isNegative() || amount.equals(Money.zero())) {
            throw new IllegalArgumentException("O valor deve ser positivo");
        }
        String trimmed = description == null ? "" : description.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_DESCRIPTION) {
            throw new IllegalArgumentException("A descrição deve ter entre 1 e 120 caracteres");
        }
        this.id = UUID.randomUUID();
        this.ownerId = Objects.requireNonNull(ownerId, "O titular é obrigatório");
        this.amount = amount;
        this.description = trimmed;
        this.occurredOn = Objects.requireNonNull(occurredOn, "A data é obrigatória");
        this.competence = YearMonth.from(occurredOn).atDay(1);
        this.createdAt = Objects.requireNonNull(now, "O instante é obrigatório");
    }

    public static IncomeEntry register(UUID ownerId, Money amount, String description, LocalDate occurredOn, Instant now) {
        return new IncomeEntry(ownerId, amount, description, occurredOn, now);
    }

    public void remove(Instant now) {
        if (deletedAt == null) {
            deletedAt = Objects.requireNonNull(now, "O instante é obrigatório");
        }
    }

    public UUID id() { return id; }
    public UUID ownerId() { return ownerId; }
    public Money amount() { return amount; }
    public String description() { return description; }
    public LocalDate occurredOn() { return occurredOn; }
    public YearMonth competence() { return YearMonth.from(competence); }
    public Instant createdAt() { return createdAt; }
    public Instant deletedAt() { return deletedAt; }
    public boolean isDeleted() { return deletedAt != null; }
}
