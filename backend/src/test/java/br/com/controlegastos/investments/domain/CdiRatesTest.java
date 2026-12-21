package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Consulta do CDI por data sobre períodos de taxa constante (ADR-0039). */
class CdiRatesTest {

    private final CdiRates rates = RealCdiRates.of(
            "2026-06-18", "0.052531", "2026-08-06", "0.051660", "2026-09-17", "0.050788");

    @Test
    void dayInsideAPeriodUsesThatPeriodRate() {
        assertThat(rates.dailyPercentOn(LocalDate.parse("2026-07-15"))).isEqualByComparingTo("0.052531");
    }

    @Test
    void changeTakesEffectOnThePeriodStartDate() {
        assertThat(rates.dailyPercentOn(LocalDate.parse("2026-08-05"))).isEqualByComparingTo("0.052531");
        assertThat(rates.dailyPercentOn(LocalDate.parse("2026-08-06"))).isEqualByComparingTo("0.051660");
    }

    @Test
    void latestPeriodContinuesBeyondTheEndOfTheSeries() {
        assertThat(rates.dailyPercentOn(LocalDate.parse("2026-12-30"))).isEqualByComparingTo("0.050788");
    }

    @Test
    void dayBeforeTheSeriesIsRejected() {
        assertThatThrownBy(() -> rates.dailyPercentOn(LocalDate.parse("2026-06-17")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(rates.firstStart()).isEqualTo(LocalDate.parse("2026-06-18"));
    }

    @Test
    void growthFactorMultipliesOneFactorPerBusinessDay() {
        CdiRates flat = RealCdiRates.of("2026-09-17", "0.050788");
        BigDecimal factor = flat.growthFactor(
                LocalDate.parse("2026-09-17"), LocalDate.parse("2026-09-19"), new BigDecimal("100.00"));
        // 2026-09-17 (qui) e 2026-09-18 (sex): duas vezes 1,00050788
        assertThat(factor).isEqualByComparingTo(
                new BigDecimal("1.00050788").multiply(new BigDecimal("1.00050788")));
    }

    @Test
    void emptySeriesIsUnavailableInsteadOfASilentFactorOfOne() {
        CdiRates empty = new CdiRates(java.util.List.of());
        assertThatThrownBy(() -> empty.growthFactor(
                LocalDate.parse("2026-09-17"), LocalDate.parse("2026-09-19"), new BigDecimal("100.00")))
                .isInstanceOf(CdiSeriesUnavailableException.class);
    }
}
