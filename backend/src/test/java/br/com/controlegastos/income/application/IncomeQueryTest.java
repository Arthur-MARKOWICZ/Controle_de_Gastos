package br.com.controlegastos.income.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.com.controlegastos.income.domain.IncomeEntry;
import br.com.controlegastos.income.infrastructure.IncomeEntryRepository;
import br.com.controlegastos.income.infrastructure.MonthlyIncomeRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IncomeQueryTest {

    private final UUID owner = UUID.randomUUID();
    private final IncomeEntryRepository extras = mock(IncomeEntryRepository.class);
    private final IncomeQuery query = new IncomeQuery(mock(MonthlyIncomeRepository.class), extras);

    private IncomeEntry entry(String amount) {
        return IncomeEntry.register(owner, Money.brl(amount), "Extra", LocalDate.of(2026, 12, 5), Instant.EPOCH);
    }

    @Test
    void sumsActiveExtrasOfTheMonthAndIsZeroWithoutExtras() {
        when(extras.findActive(owner, LocalDate.of(2026, 12, 1))).thenReturn(List.of(entry("5000.00"), entry("800.00")));

        assertThat(query.extraTotal(owner, YearMonth.of(2026, 12))).isEqualTo(Money.brl("5800.00"));
        assertThat(query.extraTotal(owner, YearMonth.of(2027, 1))).isEqualTo(Money.zero());
    }

    @Test
    void extraEntriesMapsRepositoryRowsToSnapshotsWithoutExposingTheEntity() {
        IncomeEntry entry = entry("1200.00");
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 31);
        when(extras.findTimeline(owner, from, to, "%13%", null, null, null, 3)).thenReturn(List.of(entry));

        List<IncomeQuery.ExtraIncomeSnapshot> result = query.extraEntries(owner, from, to, "%13%", null, null, null, 3);

        assertThat(result).containsExactly(new IncomeQuery.ExtraIncomeSnapshot(
                entry.id(), Money.brl("1200.00"), "Extra", LocalDate.of(2026, 12, 5), Instant.EPOCH));
    }

    @Test
    void extraTotalOfThePeriodSumsRepositoryResultWithTextFilterOnlyWhenPatternIsGiven() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 31);
        when(extras.sumTimeline(owner, from, to, true, "%13%")).thenReturn(new java.math.BigDecimal("1200"));
        when(extras.sumTimeline(owner, from, to, false, "")).thenReturn(new java.math.BigDecimal("1300.5"));

        assertThat(query.extraTotal(owner, from, to, "%13%")).isEqualTo(Money.brl("1200.00"));
        assertThat(query.extraTotal(owner, from, to, null)).isEqualTo(Money.brl("1300.50"));
    }
}
