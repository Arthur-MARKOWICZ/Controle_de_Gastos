package br.com.controlegastos.income.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.domain.IncomeEntry;
import br.com.controlegastos.income.domain.IncomeEntryNotFoundException;
import br.com.controlegastos.income.infrastructure.IncomeEntryRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IncomeEntryServiceTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-20T15:00:00Z");

    @Mock IncomeEntryRepository entries;
    @Mock AuthenticationService authentication;

    IncomeEntryService service;

    @BeforeEach
    void setUp() {
        when(authentication.currentUserId()).thenReturn(OWNER);
        service = new IncomeEntryService(entries, authentication, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private IncomeEntry entry(String amount, LocalDate date) {
        return IncomeEntry.register(OWNER, Money.brl(amount), "Extra", date, NOW);
    }

    @Test
    void registersForTheAuthenticatedOwner() {
        when(entries.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        IncomeEntry saved = service.register(Money.brl("5000.00"), "13º salário", LocalDate.of(2026, 12, 20));

        assertThat(saved.ownerId()).isEqualTo(OWNER);
        assertThat(saved.competence()).isEqualTo(YearMonth.of(2026, 12));
    }

    @Test
    void listsTheMonthWithTotalAndDefaultsToCurrentMonth() {
        when(entries.findActive(OWNER, LocalDate.of(2026, 12, 1)))
                .thenReturn(List.of(entry("5000.00", LocalDate.of(2026, 12, 20)), entry("800.00", LocalDate.of(2026, 12, 2))));

        var listing = service.list(null);

        assertThat(listing.entries()).hasSize(2);
        assertThat(listing.total()).isEqualTo(Money.brl("5800.00"));
    }

    @Test
    void emptyMonthHasZeroTotal() {
        when(entries.findActive(OWNER, LocalDate.of(2027, 1, 1))).thenReturn(List.of());

        assertThat(service.list(YearMonth.of(2027, 1)).total()).isEqualTo(Money.zero());
    }

    @Test
    void removesLogicallyOnlyOwnedActiveEntries() {
        IncomeEntry entry = entry("10.00", LocalDate.of(2026, 12, 1));
        when(entries.findActiveById(entry.id(), OWNER)).thenReturn(Optional.of(entry));

        service.remove(entry.id());

        assertThat(entry.isDeleted()).isTrue();
        UUID other = UUID.randomUUID();
        when(entries.findActiveById(other, OWNER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.remove(other)).isInstanceOf(IncomeEntryNotFoundException.class);
    }
}
