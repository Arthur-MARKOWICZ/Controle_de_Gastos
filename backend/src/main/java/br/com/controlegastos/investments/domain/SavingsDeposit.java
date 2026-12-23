package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.shared.money.MoneyJpaConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Depósito de poupança do titular. */
@Entity
@Table(name = "savings_deposit")
public class SavingsDeposit {

    /** Início da regra atual da poupança (Lei 12.703/2012). */
    private static final LocalDate FIRST_DATE = LocalDate.of(2012, 5, 4);

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Convert(converter = MoneyJpaConverter.class)
    @Column(nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money amount;

    @Column(name = "deposit_date", nullable = false)
    private LocalDate depositDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SavingsDeposit() {
    }

    public static SavingsDeposit register(UUID ownerId, Money amount, LocalDate depositDate,
                                          LocalDate today, Instant now) {
        if (amount.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O valor deve ser maior que zero");
        }
        if (depositDate.isBefore(FIRST_DATE) || depositDate.isAfter(today)) {
            throw new IllegalArgumentException("A data do depósito deve estar entre 2012-05-04 e hoje");
        }
        SavingsDeposit deposit = new SavingsDeposit();
        deposit.id = UUID.randomUUID();
        deposit.ownerId = ownerId;
        deposit.amount = amount;
        deposit.depositDate = depositDate;
        deposit.createdAt = now;
        return deposit;
    }

    public static LocalDate firstDate() {
        return FIRST_DATE;
    }

    public UUID id() {
        return id;
    }

    public Money amount() {
        return amount;
    }

    public LocalDate depositDate() {
        return depositDate;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
