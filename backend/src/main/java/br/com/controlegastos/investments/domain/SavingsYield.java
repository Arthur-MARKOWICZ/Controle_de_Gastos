package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import java.util.function.Function;

/** Saldo da poupança: crédito no aniversário pela taxa do início de cada período (série 195). */
public final class SavingsYield {

    private SavingsYield() {
    }

    /** {@code monthlyPercentByStart}: taxa em % ao mês por data de início do período. */
    public static Money balance(Money amount, LocalDate depositDate, LocalDate today,
                                Map<LocalDate, BigDecimal> monthlyPercentByStart) {
        return balance(amount, depositDate, today, monthlyPercentByStart::get);
    }

    public static Money balance(Money amount, LocalDate depositDate, LocalDate today,
                                Function<LocalDate, BigDecimal> monthlyPercentByStart) {
        // dias 29, 30 e 31 fazem aniversário no dia 1 do mês seguinte
        LocalDate anchor = depositDate.getDayOfMonth() >= 29
                ? depositDate.plusMonths(1).withDayOfMonth(1) : depositDate;
        BigDecimal balance = amount.amount();
        for (int month = 0; !anchor.plusMonths(month + 1L).isAfter(today); month++) {
            BigDecimal rate = monthlyPercentByStart.apply(anchor.plusMonths(month));
            if (rate == null) continue; // período sem taxa conhecida não é creditado
            balance = balance.multiply(BigDecimal.ONE.add(rate.movePointLeft(2)), MathContext.DECIMAL128);
        }
        return Money.brl(balance.setScale(Money.SCALE, RoundingMode.HALF_EVEN));
    }
}
