package br.com.controlegastos.envelopes.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import org.springframework.modulith.NamedInterface;

/** Situação derivada do prazo de uma meta de acumulação; nunca é persistida (ADR-0042). */
@NamedInterface
public record SavingsDeadline(YearMonth targetMonth, Status status, int monthsLeft, Money monthlyRequired) {

    @NamedInterface
    public enum Status { OPEN, REACHED, OVERDUE }

    public static SavingsDeadline of(YearMonth targetMonth, Money target, Money available, LocalDate today) {
        // Meses do corrente até o prazo, inclusive; zero quando o prazo passou.
        int monthsLeft = (int) Math.max(0, ChronoUnit.MONTHS.between(YearMonth.from(today), targetMonth) + 1);
        if (available.compareTo(target) >= 0) {
            return new SavingsDeadline(targetMonth, Status.REACHED, monthsLeft, Money.zero());
        }
        if (monthsLeft == 0) {
            return new SavingsDeadline(targetMonth, Status.OVERDUE, 0, null);
        }
        Money monthly = Money.brl(target.subtract(available).amount()
                .divide(BigDecimal.valueOf(monthsLeft), Money.SCALE, RoundingMode.CEILING));
        return new SavingsDeadline(targetMonth, Status.OPEN, monthsLeft, monthly);
    }
}
