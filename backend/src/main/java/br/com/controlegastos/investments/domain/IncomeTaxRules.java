package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Estimativa de IOF e IR (ADR-0047). Tabelas e datas de corte ficam no código:
 * Lei 11.033/2004, Decreto 6.306/2007 (anexo), Lei 15.588/2026, LC 224/2025 e Lei 15.270/2025.
 */
public final class IncomeTaxRules {

    private static final int[] IOF_PERCENT_BY_DAY = {
            96, 93, 90, 86, 83, 80, 76, 73, 70, 66, 63, 60, 56, 53, 50,
            46, 43, 40, 36, 33, 30, 26, 23, 20, 16, 13, 10, 6, 3, 0};
    private static final LocalDate LCI_LCA_TAXED_FROM = LocalDate.of(2027, 1, 1);
    private static final LocalDate RULES_2026 = LocalDate.of(2026, 1, 1);
    private static final BigDecimal DIVIDEND_MONTH_LIMIT = new BigDecimal("50000.00");

    public record Taxes(Money iof, Money incomeTax) {

        public static final Taxes NONE = new Taxes(Money.zero(), Money.zero());

        public Money total() {
            return iof.add(incomeTax);
        }
    }

    private IncomeTaxRules() {
    }

    /** Dias corridos entre a aplicação e o menor entre hoje e o vencimento. */
    public static long holdingDays(LocalDate start, LocalDate today, LocalDate maturity) {
        return ChronoUnit.DAYS.between(start, today.isBefore(maturity) ? today : maturity);
    }

    /** CDB e Tesouro: IOF sobre o rendimento e IR regressivo sobre o que sobra. */
    public static Taxes fixedIncome(Money yield, long days) {
        if (yield.compareTo(Money.zero()) <= 0) return Taxes.NONE;
        int iofPercent = days >= IOF_PERCENT_BY_DAY.length
                ? 0 : IOF_PERCENT_BY_DAY[(int) Math.max(days, 1) - 1];
        Money iof = percent(yield, BigDecimal.valueOf(iofPercent));
        String rate = days <= 180 ? "22.5" : days <= 360 ? "20" : days <= 720 ? "17.5" : "15";
        return new Taxes(iof, percent(yield.subtract(iof), new BigDecimal(rate)));
    }

    public static boolean lciLcaExempt(LocalDate issueDate) {
        return issueDate.isBefore(LCI_LCA_TAXED_FROM);
    }

    public static Taxes lciLca(Money yield, LocalDate issueDate) {
        if (lciLcaExempt(issueDate) || yield.compareTo(Money.zero()) <= 0) return Taxes.NONE;
        return new Taxes(Money.zero(), percent(yield, BigDecimal.valueOf(5)));
    }

    /** {@code monthDividends}: soma dos dividendos da mesma empresa no mês do pagamento. */
    public static Money investmentIncome(IncomeType type, Money gross, LocalDate paidOn, Money monthDividends) {
        boolean from2026 = !paidOn.isBefore(RULES_2026);
        return switch (type) {
            case JCP -> percent(gross, new BigDecimal(from2026 ? "17.5" : "15"));
            case DIVIDEND -> from2026 && monthDividends.amount().compareTo(DIVIDEND_MONTH_LIMIT) > 0
                    ? percent(gross, BigDecimal.TEN) : Money.zero();
            case FII_INCOME, AMORTIZATION -> Money.zero();
        };
    }

    private static Money percent(Money base, BigDecimal percent) {
        return Money.brl(base.amount().multiply(percent).movePointLeft(2)
                .setScale(Money.SCALE, RoundingMode.HALF_EVEN));
    }
}
