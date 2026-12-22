package br.com.controlegastos.ledger.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * Projeção de saldo sem estado (ADR-0042). A contagem inclui o mês corrente.
 * shortcut: renda, aportes e recorrências já lançados no mês corrente contam de novo no mês 1; rever se o erro incomodar.
 */
public final class BalanceProjection {

    private BalanceProjection() {
    }

    public record Goal(UUID envelopeId, String name, Money target, Money available,
                       Money recurringContribution, Money extraContribution) {
    }

    public record GoalProjection(UUID envelopeId, String name, Money monthlyContribution,
                                 Money balance12, Money balance24, YearMonth reachMonth) {
    }

    public record Scenario(Money monthlySurplus, Money freeAfterContributions, Money balance12, Money balance24,
                           List<GoalProjection> goals) {
    }

    /** Verba como teto: o maior entre o valor-base e as recorrências, para não contar a mesma despesa duas vezes. */
    public static Money envelopeOutflow(Money base, Money recurringExpenses) {
        return base.compareTo(recurringExpenses) >= 0 ? base : recurringExpenses;
    }

    public static Money annualOutflow(Money annualAmount) {
        return Money.brl(annualAmount.amount().divide(BigDecimal.valueOf(12), Money.SCALE, RoundingMode.CEILING));
    }

    /** @param outflow saída mensal das verbas, já descontados os cortes */
    public static Scenario project(Money income, Money outflow, List<Goal> goals, YearMonth currentMonth) {
        Money surplus = income.subtract(outflow);
        Money saved = goals.stream().map(Goal::available).reduce(Money.zero(), Money::add);
        Money free = surplus;
        List<GoalProjection> projections = new java.util.ArrayList<>();
        for (Goal goal : goals) {
            Money contribution = goal.recurringContribution().add(goal.extraContribution());
            free = free.subtract(contribution);
            projections.add(new GoalProjection(goal.envelopeId(), goal.name(), contribution,
                    after(goal.available(), contribution, 12), after(goal.available(), contribution, 24),
                    reachMonth(goal, contribution, currentMonth)));
        }
        return new Scenario(surplus, free, after(saved, surplus, 12), after(saved, surplus, 24), projections);
    }

    private static Money after(Money start, Money monthly, int months) {
        return start.add(monthly.multiply(months));
    }

    private static YearMonth reachMonth(Goal goal, Money contribution, YearMonth currentMonth) {
        if (goal.available().compareTo(goal.target()) >= 0) return currentMonth;
        if (contribution.equals(Money.zero())) return null;
        BigDecimal months = goal.target().subtract(goal.available()).amount()
                .divide(contribution.amount(), 0, RoundingMode.CEILING);
        // Além de um século não há previsão útil (e o mês deixaria o formato YYYY-MM).
        if (months.compareTo(BigDecimal.valueOf(1200)) > 0) return null;
        return currentMonth.plusMonths(months.longValueExact() - 1);
    }
}
