package br.com.controlegastos.business.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Limites de faturamento do MEI por vigência (ADR-0048). Mudança de lei é uma linha nova.
 * Não cobre o MEI transportador de cargas.
 */
public final class MeiLimits {

    public record Limit(int fromYear, BigDecimal annual, BigDecimal monthly, String law, LocalDate checkedOn) {
    }

    private static final LocalDate CHECKED_ON = LocalDate.of(2026, 12, 23);
    private static final String LC_238 = "LC 238/2026";

    /** Da vigência mais nova para a mais antiga. */
    private static final List<Limit> LIMITS = List.of(
            limit(2028, "140000.00", "11666.67", LC_238),
            limit(2027, "110000.00", "9166.67", LC_238),
            limit(0, "81000.00", "6750.00", "LC 123/2006 (redação da LC 155/2016)"));

    private MeiLimits() {
    }

    public static Limit forYear(int year) {
        return LIMITS.stream().filter(limit -> year >= limit.fromYear()).findFirst().orElseThrow();
    }

    /** No ano de abertura: mensal × meses até dezembro (fração conta inteira), sem passar do anual. */
    public static BigDecimal limitFor(int year, LocalDate openingDate) {
        Limit limit = forYear(year);
        if (year != openingDate.getYear()) return limit.annual();
        int months = 13 - openingDate.getMonthValue();
        return limit.monthly().multiply(BigDecimal.valueOf(months)).min(limit.annual());
    }

    private static Limit limit(int fromYear, String annual, String monthly, String law) {
        return new Limit(fromYear, new BigDecimal(annual), new BigDecimal(monthly), law, CHECKED_ON);
    }
}
