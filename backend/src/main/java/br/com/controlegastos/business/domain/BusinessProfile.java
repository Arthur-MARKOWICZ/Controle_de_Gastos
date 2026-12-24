package br.com.controlegastos.business.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Um por conta. Desativar mantém a linha: o histórico continua separado e a reativação recupera tudo. */
@Entity
@Table(name = "business_profile")
public class BusinessProfile {

    @Id
    @Column(name = "owner_id")
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private BusinessType type;

    @Column(name = "opening_date")
    private LocalDate openingDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "budget_mode", nullable = false, length = 10)
    private BudgetMode budgetMode = BudgetMode.SEPARATE;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BusinessProfile() {
    }

    public BusinessProfile(UUID ownerId, Instant now) {
        this.ownerId = Objects.requireNonNull(ownerId);
        this.createdAt = Objects.requireNonNull(now);
    }

    public void configure(BusinessType type, LocalDate openingDate, BudgetMode budgetMode, LocalDate today,
                          Instant now) {
        Objects.requireNonNull(type);
        if (type == BusinessType.MEI && (openingDate == null || openingDate.isAfter(today))) {
            throw new IllegalArgumentException("O MEI exige uma data de abertura que não seja futura");
        }
        this.type = type;
        this.openingDate = type == BusinessType.MEI ? openingDate : null;
        this.budgetMode = Objects.requireNonNull(budgetMode);
        this.active = true;
        this.updatedAt = now;
    }

    public void deactivate(Instant now) {
        this.active = false;
        this.updatedAt = now;
    }

    public UUID ownerId() { return ownerId; }
    public BusinessType type() { return type; }
    public LocalDate openingDate() { return openingDate; }
    public BudgetMode budgetMode() { return budgetMode; }
    public boolean active() { return active; }
}
