package br.com.controlegastos.investments.domain;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Crédito no aniversário (spec investments/savings-positions). Taxas em % ao mês, por início de período. */
class SavingsYieldTest {

    private static Map<LocalDate, BigDecimal> rates(String... starts) {
        return java.util.Arrays.stream(starts)
                .collect(Collectors.toMap(LocalDate::parse, start -> new BigDecimal("0.5000")));
    }

    private static Money balance(String depositDate, String today, Map<LocalDate, BigDecimal> rates) {
        return SavingsYield.balance(
                Money.brl("1000.00"), LocalDate.parse(depositDate), LocalDate.parse(today), rates);
    }

    @Test
    void twoAnniversariesCompoundAndRoundOnlyAtTheEnd() {
        assertThat(balance("2026-09-10", "2026-11-10", rates("2026-09-10", "2026-10-10")))
                .isEqualTo(Money.brl("1010.02"));
    }

    @Test
    void dayBeforeTheAnniversaryHasNoCredit() {
        assertThat(balance("2026-11-10", "2026-12-09", rates("2026-11-10"))).isEqualTo(Money.brl("1000.00"));
        assertThat(balance("2026-11-10", "2026-12-10", rates("2026-11-10"))).isEqualTo(Money.brl("1005.00"));
    }

    @ParameterizedTest
    @CsvSource({"2026-01-29", "2026-01-30", "2026-01-31"})
    void lastDaysOfTheMonthHaveTheAnniversaryOnTheFirst(String depositDate) {
        Map<LocalDate, BigDecimal> rates = rates("2026-02-01");

        assertThat(balance(depositDate, "2026-02-28", rates)).isEqualTo(Money.brl("1000.00"));
        assertThat(balance(depositDate, "2026-03-01", rates)).isEqualTo(Money.brl("1005.00"));
    }

    @Test
    void periodWithoutKnownRateIsNotCredited() {
        assertThat(balance("2026-09-10", "2026-11-10", rates("2026-09-10"))).isEqualTo(Money.brl("1005.00"));
        assertThat(balance("2026-09-10", "2026-11-10", Map.of())).isEqualTo(Money.brl("1000.00"));
    }
}
