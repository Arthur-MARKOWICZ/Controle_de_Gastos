package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

/** Rendimento de ações, FIIs e Fiagros por Dietz modificado (investments/portfolio-returns). */
public final class PortfolioReturns {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PortfolioReturns() {
    }

    public enum Kind { PURCHASE, SALE, INCOME }

    public enum Reason { MISSING_SNAPSHOT, INCOMPLETE_SNAPSHOT, NON_POSITIVE_BASE, RETROACTIVE_ENTRY }

    public record Flow(Kind kind, Money amount, LocalDate date, Instant recordedAt) {
    }

    public record MonthReturn(YearMonth month, BigDecimal returnPct, Reason reason) {
    }

    public static MonthReturn monthly(YearMonth month, PortfolioSnapshot previous, PortfolioSnapshot current,
                                      List<Flow> flows) {
        if (previous == null || current == null) return omitted(month, Reason.MISSING_SNAPSHOT);
        if (!previous.complete() || !current.complete()) return omitted(month, Reason.INCOMPLETE_SNAPSHOT);
        boolean retroactive = flows.stream().filter(flow -> flow.kind() != Kind.INCOME)
                .anyMatch(flow -> missingFromClosing(flow, month, current) || missingFromOpening(flow, month, previous));
        if (retroactive) return omitted(month, Reason.RETROACTIVE_ENTRY);

        BigDecimal start = value(previous);
        BigDecimal gain = value(current).subtract(start);
        BigDecimal base = start;
        BigDecimal days = BigDecimal.valueOf(month.lengthOfMonth());
        for (Flow flow : flows) {
            if (!YearMonth.from(flow.date()).equals(month)) continue;
            BigDecimal amount = flow.amount().amount();
            if (flow.kind() == Kind.INCOME) {
                gain = gain.add(amount);
                continue;
            }
            BigDecimal signed = flow.kind() == Kind.PURCHASE ? amount : amount.negate();
            gain = gain.subtract(signed);
            BigDecimal weight = BigDecimal.valueOf(month.lengthOfMonth() - flow.date().getDayOfMonth());
            base = base.add(signed.multiply(weight).divide(days, MathContext.DECIMAL128));
        }
        if (base.signum() <= 0) return omitted(month, Reason.NON_POSITIVE_BASE);
        return new MonthReturn(month,
                gain.multiply(HUNDRED).divide(base, 2, RoundingMode.HALF_EVEN), null);
    }

    /**
     * Encadeia os meses de um ano, em ordem, a partir do primeiro com retorno.
     * Nulo se não houver nenhum ou se faltar algum depois do primeiro.
     */
    public static BigDecimal yearToDate(List<MonthReturn> months) {
        BigDecimal factor = null;
        for (MonthReturn month : months) {
            if (month.returnPct() == null) {
                if (factor != null) return null;
                continue;
            }
            BigDecimal step = BigDecimal.ONE.add(month.returnPct().movePointLeft(2));
            factor = factor == null ? step : factor.multiply(step, MathContext.DECIMAL128);
        }
        return factor == null ? null
                : factor.subtract(BigDecimal.ONE).movePointRight(2).setScale(2, RoundingMode.HALF_EVEN);
    }

    /** Lançamento até o fim do mês que a foto de V1 não viu; sem a hora dela, vale o fim do mês. */
    private static boolean missingFromClosing(Flow flow, YearMonth month, PortfolioSnapshot closing) {
        LocalDate end = month.atEndOfMonth();
        if (flow.date().isAfter(end)) return false;
        return closing.recordedAt() == null
                ? LocalDate.ofInstant(flow.recordedAt(), SAO_PAULO).isAfter(end)
                : flow.recordedAt().isAfter(closing.recordedAt());
    }

    /** Lançamento do mês anterior que a foto de V0 não viu; sem a hora dela, vale o fim daquele mês. */
    private static boolean missingFromOpening(Flow flow, YearMonth month, PortfolioSnapshot opening) {
        LocalDate end = month.minusMonths(1).atEndOfMonth();
        if (flow.date().isAfter(end)) return false;
        return opening.recordedAt() == null
                ? LocalDate.ofInstant(flow.recordedAt(), SAO_PAULO).isAfter(end)
                : flow.recordedAt().isAfter(opening.recordedAt());
    }

    private static MonthReturn omitted(YearMonth month, Reason reason) {
        return new MonthReturn(month, null, reason);
    }

    private static BigDecimal value(PortfolioSnapshot snapshot) {
        return snapshot.stocks().current().add(snapshot.fiis().current()).add(snapshot.fiagros().current()).amount();
    }
}
