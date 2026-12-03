package br.com.controlegastos.income.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IncomeEntryTest {

    private static final Instant NOW = Instant.parse("2026-12-20T15:00:00Z");
    private final UUID owner = UUID.randomUUID();

    @Test
    void derivesCompetenceFromTheDateAndTrimsDescription() {
        IncomeEntry entry = IncomeEntry.register(
                owner, Money.brl("5000.00"), "  13º salário ", LocalDate.of(2026, 12, 20), NOW);

        assertThat(entry.competence()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(entry.description()).isEqualTo("13º salário");
        assertThat(entry.amount()).isEqualTo(Money.brl("5000.00"));
    }

    @Test
    void rejectsNonPositiveAmountAndInvalidDescription() {
        LocalDate date = LocalDate.of(2026, 12, 20);
        assertThatThrownBy(() -> IncomeEntry.register(owner, Money.zero(), "PLR", date, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IncomeEntry.register(owner, Money.brl("1.00"), "  ", date, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> IncomeEntry.register(owner, Money.brl("1.00"), "x".repeat(121), date, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void removalIsLogicalAndIdempotent() {
        IncomeEntry entry = IncomeEntry.register(owner, Money.brl("1.00"), "Freela", LocalDate.of(2026, 12, 1), NOW);

        entry.remove(NOW);
        entry.remove(NOW.plusSeconds(60));

        assertThat(entry.isDeleted()).isTrue();
        assertThat(entry.deletedAt()).isEqualTo(NOW);
    }
}
