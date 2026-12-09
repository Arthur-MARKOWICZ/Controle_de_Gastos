package br.com.controlegastos.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.income.application.IncomeQuery.ExtraIncomeSnapshot;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TimelineServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);
    private static final Instant T0 = Instant.parse("2026-12-09T10:00:00Z");

    @Mock LedgerEntryRepository entries;
    @Mock IncomeQuery incomes;
    @Mock AuthenticationService authentication;

    private final UUID user = UUID.randomUUID();
    private final UUID envelope = UUID.randomUUID();
    private final List<LedgerEntry> expenses = new ArrayList<>();
    private final List<ExtraIncomeSnapshot> extras = new ArrayList<>();
    private TimelineService service;

    @BeforeEach
    void setUp() {
        service = new TimelineService(entries, incomes, authentication);
        lenient().when(authentication.currentUserId()).thenReturn(user);
    }

    /** Simula o keyset do banco sobre as listas em memória, na ordem do feed. */
    private void fakeSources() {
        when(entries.findTimeline(any(), any(), any(), any(), any(), any(), any(), anyInt())).thenAnswer(call -> {
            LocalDate d = call.getArgument(4);
            Instant c = call.getArgument(5);
            UUID id = call.getArgument(6);
            int limit = call.getArgument(7);
            return expenses.stream()
                    .filter(e -> d == null || TimelineService.COMPARATOR.compare(event(e), at(d, c, id)) > 0)
                    .sorted((a, b) -> TimelineService.COMPARATOR.compare(event(a), event(b)))
                    .limit(limit).toList();
        });
        when(incomes.extraEntries(any(), any(), any(), any(), any(), any(), any(), anyInt())).thenAnswer(call -> {
            LocalDate d = call.getArgument(4);
            Instant c = call.getArgument(5);
            UUID id = call.getArgument(6);
            int limit = call.getArgument(7);
            return extras.stream()
                    .filter(e -> d == null || TimelineService.COMPARATOR.compare(event(e), at(d, c, id)) > 0)
                    .sorted((a, b) -> TimelineService.COMPARATOR.compare(event(a), event(b)))
                    .limit(limit).toList();
        });
    }

    private static TimelineService.TimelineEvent at(LocalDate d, Instant c, UUID id) {
        return new TimelineService.TimelineEvent(id, TimelineService.TimelineType.EXPENSE, d, c, Money.zero(), null, null, null);
    }

    private static TimelineService.TimelineEvent event(LedgerEntry e) {
        return TimelineService.expense(e);
    }

    private static TimelineService.TimelineEvent event(ExtraIncomeSnapshot e) {
        return TimelineService.income(e);
    }

    private LedgerEntry expense(String date, Instant createdAt, String description) {
        LedgerEntry e = LedgerEntry.expense(envelope, user, user, Money.brl("10.00"), LocalDate.parse(date), description, createdAt);
        expenses.add(e);
        return e;
    }

    private ExtraIncomeSnapshot income(String date, Instant createdAt, String description) {
        ExtraIncomeSnapshot s = new ExtraIncomeSnapshot(UUID.randomUUID(), Money.brl("1200.00"), description, LocalDate.parse(date), createdAt);
        extras.add(s);
        return s;
    }

    private List<String> descriptions(TimelineService.TimelinePage page) {
        return page.items().stream().map(TimelineService.TimelineEvent::description).toList();
    }

    @Test
    void mergesExpensesAndIncomesByDateThenCreatedAt() {
        fakeSources();
        expense("2026-12-09", T0, "Mercado");
        income("2026-12-08", T0, "13º salário");
        expense("2026-12-08", T0.plusSeconds(60), "Uber");

        TimelineService.TimelinePage page = service.timeline(FROM, TO, null, null, null, null, 20);

        assertThat(descriptions(page)).containsExactly("Mercado", "Uber", "13º salário");
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void fullTieIsBrokenByIdTextDescending() {
        fakeSources();
        for (int i = 0; i < 5; i++) expense("2026-12-09", T0, "x" + i);
        income("2026-12-09", T0, "inc");

        List<String> ids = service.timeline(FROM, TO, null, null, null, null, 20).items().stream()
                .map(i -> i.id().toString()).toList();

        assertThat(ids).isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    void walksFiveItemsInPagesOfTwoWithoutDuplicatesOrGaps() {
        fakeSources();
        expense("2026-12-09", T0, "a");
        expense("2026-12-09", T0, "b");
        expense("2026-12-09", T0, "c");
        income("2026-12-09", T0.minusSeconds(5), "d");
        expense("2026-12-07", T0, "e");
        List<String> all = descriptions(service.timeline(FROM, TO, null, null, null, null, 100));

        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            TimelineService.TimelinePage page = service.timeline(FROM, TO, null, null, null, cursor, 2);
            seen.addAll(descriptions(page));
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null);

        assertThat(seen).containsExactlyElementsOf(all).hasSize(5);
        assertThat(pages).isEqualTo(3);
    }

    @Test
    void newerItemRegisteredBetweenPagesDoesNotShiftNextPage() {
        fakeSources();
        expense("2026-12-09", T0, "a");
        expense("2026-12-08", T0, "b");
        expense("2026-12-07", T0, "c");
        TimelineService.TimelinePage first = service.timeline(FROM, TO, null, null, null, null, 2);

        expense("2026-12-09", T0.plusSeconds(99), "novo");
        TimelineService.TimelinePage second = service.timeline(FROM, TO, null, null, null, first.nextCursor(), 2);

        assertThat(descriptions(first)).containsExactly("a", "b");
        assertThat(descriptions(second)).containsExactly("c");
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void typesSelectOnlyTheRequestedSources() {
        fakeSources();
        expense("2026-12-09", T0, "g");
        income("2026-12-09", T0, "r");

        assertThat(descriptions(service.timeline(FROM, TO, "INCOME", null, null, null, 20))).containsExactly("r");
        assertThat(descriptions(service.timeline(FROM, TO, "EXPENSE", null, null, null, 20))).containsExactly("g");
        assertThat(service.timeline(FROM, TO, "EXPENSE,INCOME", null, null, null, 20).items()).hasSize(2);
        assertThat(service.timeline(FROM, TO, "", null, null, null, 20).items()).hasSize(2);
    }

    @Test
    void authorOthersExcludesIncomeSource() {
        fakeSources();
        expense("2026-12-09", T0, "g");
        income("2026-12-09", T0, "r");

        assertThat(descriptions(service.timeline(FROM, TO, null, null, "ME", null, 20))).containsExactlyInAnyOrder("g", "r");
        service.timeline(FROM, TO, null, null, "OTHERS", null, 20);

        verify(incomes, times(1)).extraEntries(any(), any(), any(), any(), any(), any(), any(), anyInt());
    }

    @Test
    void searchTermIsNormalizedAndForwardedAsLikePattern() {
        when(entries.findTimeline(any(), any(), any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());
        when(incomes.extraEntries(any(), any(), any(), any(), any(), any(), any(), anyInt())).thenReturn(List.of());

        service.timeline(FROM, TO, null, "  10%_  ", null, null, 20);

        verify(incomes).extraEntries(user, FROM, TO, "%10\\%\\_%", null, null, null, 21);
    }

    @Test
    void rejectsInvalidInputs() {
        assertThatThrownBy(() -> service.timeline(FROM, TO, null, null, null, "abc", 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(FROM, TO, null, null, null, "YWJj", 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(FROM, TO, null, null, null, null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(FROM, TO, null, null, null, null, 101)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(TO, FROM, null, null, null, null, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(FROM, TO, "FOO", null, null, null, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(FROM, TO, null, null, "ANY", null, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.timeline(FROM, TO, null, "a".repeat(141), null, null, 20)).isInstanceOf(IllegalArgumentException.class);
    }
}
