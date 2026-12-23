package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.shared.money.MoneyJpaConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Provento lançado à mão pelo titular. */
@Entity
@Table(name = "investment_income")
public class InvestmentIncome {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(nullable = false, length = 6)
    private String ticker;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private IncomeType type;

    @Column(name = "payment_date", nullable = false)
    private LocalDate paymentDate;

    @Convert(converter = MoneyJpaConverter.class)
    @Column(name = "gross_amount", nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money grossAmount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected InvestmentIncome() {
    }

    public static InvestmentIncome register(UUID ownerId, B3Ticker ticker, IncomeType type, LocalDate paymentDate,
                                            Money grossAmount, LocalDate today, Instant now) {
        if (paymentDate.isAfter(today)) throw new IllegalArgumentException("A data de pagamento não pode ser futura");
        if (grossAmount.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O valor bruto deve ser maior que zero");
        }
        InvestmentIncome income = new InvestmentIncome();
        income.id = UUID.randomUUID();
        income.ownerId = ownerId;
        income.ticker = ticker.value();
        income.type = type;
        income.paymentDate = paymentDate;
        income.grossAmount = grossAmount;
        income.createdAt = now;
        return income;
    }

    public UUID id() {
        return id;
    }

    public String ticker() {
        return ticker;
    }

    public IncomeType type() {
        return type;
    }

    public LocalDate paymentDate() {
        return paymentDate;
    }

    public Money grossAmount() {
        return grossAmount;
    }
}
