package br.com.controlegastos.investments.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/** Períodos do CDI já carregados, consultados por data (ADR-0039). Sem acesso a banco. */
public final class CdiRates {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final List<CdiRatePeriod> periods;

    public CdiRates(List<CdiRatePeriod> periods) {
        this.periods = periods.stream().sorted(Comparator.comparing(CdiRatePeriod::startDate)).toList();
    }

    /** Início do primeiro período: a data mínima de um CDB CDI. */
    public LocalDate firstStart() {
        if (periods.isEmpty()) throw new CdiSeriesUnavailableException();
        return periods.getFirst().startDate();
    }

    /** CDI diário em % do período que cobre {@code date}; o último vale para sempre. */
    public BigDecimal dailyPercentOn(LocalDate date) {
        if (periods.isEmpty() || date.isBefore(firstStart())) {
            throw new IllegalArgumentException("Não há CDI conhecido para a data " + date);
        }
        return periods.stream().filter(p -> !p.startDate().isAfter(date))
                .reduce((first, second) -> second).orElseThrow().dailyPercent();
    }

    /**
     * Fator acumulado {@code Π (1 + cdiPercent/100 × CDI/100)} de um fator por dia útil D com
     * {@code startInclusive <= D < endExclusive}. Potência inteira por período, sem double.
     */
    public BigDecimal growthFactor(LocalDate startInclusive, LocalDate endExclusive, BigDecimal cdiPercent) {
        if (periods.isEmpty()) throw new CdiSeriesUnavailableException();
        BigDecimal factor = BigDecimal.ONE;
        if (!startInclusive.isBefore(endExclusive)) return factor;
        BigDecimal share = cdiPercent.divide(HUNDRED, MathContext.DECIMAL128);
        for (int i = 0; i < periods.size(); i++) {
            LocalDate from = periods.get(i).startDate();
            LocalDate to = i + 1 < periods.size() ? periods.get(i + 1).startDate() : endExclusive;
            LocalDate sliceStart = from.isAfter(startInclusive) ? from : startInclusive;
            LocalDate sliceEnd = to.isBefore(endExclusive) ? to : endExclusive;
            if (!sliceStart.isBefore(sliceEnd)) continue;
            int days = BusinessDays.count(sliceStart, sliceEnd);
            BigDecimal daily = share.multiply(
                    periods.get(i).dailyPercent().divide(HUNDRED, MathContext.DECIMAL128), MathContext.DECIMAL128);
            factor = factor.multiply(BigDecimal.ONE.add(daily).pow(days, MathContext.DECIMAL128),
                    MathContext.DECIMAL128);
        }
        return factor;
    }
}
