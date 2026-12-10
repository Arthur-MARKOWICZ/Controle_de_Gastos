package br.com.controlegastos.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.income.application.IncomeQuery.ExtraIncomeSnapshot;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.domain.MonthClosingAck;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository.AuthorFilter;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository.HistoryFilter;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRevisionRepository;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRevisionRepository.RevisionEvent;
import br.com.controlegastos.ledger.infrastructure.MonthClosingAckRepository;
import br.com.controlegastos.ledger.infrastructure.RecurringOccurrenceRepository;
import br.com.controlegastos.ledger.infrastructure.RecurringOccurrenceRepository.ConfirmedEvent;
import br.com.controlegastos.ledger.infrastructure.TimelineWindow;
import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.math.BigDecimal;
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
    @Mock LedgerEntryRevisionRepository revisions;
    @Mock RecurringOccurrenceRepository occurrences;
    @Mock MonthClosingAckRepository acks;

    private final UUID user = UUID.randomUUID();
    private final UUID envelope = UUID.randomUUID();
    private final List<LedgerEntry> expenses = new ArrayList<>();
    private final List<ExtraIncomeSnapshot> extras = new ArrayList<>();
    private TimelineService service;

    @BeforeEach
    void setUp() {
        service = new TimelineService(entries, incomes, revisions, occurrences, acks, authentication);
        lenient().when(authentication.currentUserId()).thenReturn(user);
        lenient().when(entries.sumHistory(any(), any(), any(), any(HistoryFilter.class))).thenReturn(BigDecimal.ZERO);
        lenient().when(incomes.extraTotal(any(), any(), any(), any())).thenReturn(Money.zero());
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
        return new TimelineService.TimelineEvent(id, TimelineService.TimelineType.EXPENSE, d, c, Money.zero(), null, null, null, null, null);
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

    private static final UUID ENTRY = UUID.randomUUID();
    // 2026-12-10T02:30Z = 2026-12-09 23:30 em America/Sao_Paulo.
    private static final Instant NIGHT = Instant.parse("2026-12-10T02:30:00Z");

    private RevisionEvent edit(String prevAmount, String prevDesc, String amount, String desc, UUID prevEnvelope, UUID newEnvelope) {
        return new RevisionEvent(UUID.randomUUID(), ENTRY, "EDIT", NIGHT, new BigDecimal(amount), desc,
                new BigDecimal(prevAmount), prevDesc, prevEnvelope, newEnvelope);
    }

    private String summaryOf(RevisionEvent event) {
        when(revisions.findTimeline(any(), any())).thenReturn(List.of(event));
        return service.timeline(FROM, TO, "EXPENSE_EDITED", null, null, null, 20).items().get(0).summary();
    }

    @Test
    void acceptsAllSixTypesAndStillRejectsUnknown() {
        String all = "EXPENSE,INCOME,MONTH_CLOSING,RECURRING_CONFIRMED,EXPENSE_EDITED,EXPENSE_DELETED";
        assertThat(service.timeline(FROM, TO, all, null, null, null, 20).items()).isEmpty();
        assertThatThrownBy(() -> service.timeline(FROM, TO, "EXPENSE_EDITED,FOO", null, null, null, 20))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void editSummaryListsOnlyChangedFieldsInPtBr() {
        UUID env = UUID.randomUUID();
        assertThat(summaryOf(edit("86.40", "Mercado", "90.00", "Supermercado", env, env)))
                .isEqualTo("Valor: R$ 86,40 → R$ 90,00; Descrição: Mercado → Supermercado");
        assertThat(summaryOf(edit("34.50", "Uber", "40.00", "Uber", env, env))).isEqualTo("Valor: R$ 34,50 → R$ 40,00");
        assertThat(summaryOf(edit("1234.50", "Uber", "1234.50", "Uber", env, UUID.randomUUID()))).isEqualTo("Verba alterada");
        assertThat(summaryOf(edit("10.00", "Uber", "10.00", "Uber", env, env))).isEqualTo("Sem alterações");
        assertThat(summaryOf(edit("1234.50", null, "1234.50", "Mercado", env, env))).isEqualTo("Descrição: (sem descrição) → Mercado");
    }

    @Test
    void mapsSystemSourcesToEventsAtTheirInstantInSaoPaulo() {
        UUID env = UUID.randomUUID();
        RevisionEvent edited = edit("86.40", "Mercado", "90.00", "Supermercado", env, env);
        RevisionEvent deleted = new RevisionEvent(UUID.randomUUID(), ENTRY, "DELETE", NIGHT.plusSeconds(60),
                new BigDecimal("52.00"), "Cinema", new BigDecimal("52.00"), "Cinema", env, env);
        when(revisions.findTimeline(any(), any())).thenReturn(List.of(deleted, edited));
        UUID occurrence = UUID.randomUUID();
        when(occurrences.findConfirmedTimeline(any(), any())).thenReturn(List.of(
                new ConfirmedEvent(occurrence, ENTRY, NIGHT, new BigDecimal("125.00"), "Internet")));
        when(acks.findTimeline(any(), any(), any(), anyBoolean(), anyString())).thenReturn(List.of(new MonthClosingAck(user, "2026-11", NIGHT)));

        List<TimelineService.TimelineEvent> items = service.timeline(FROM, TO, null, null, null, null, 20).items();

        assertThat(items).extracting(TimelineService.TimelineEvent::type).containsExactlyInAnyOrder(
                TimelineService.TimelineType.EXPENSE_DELETED, TimelineService.TimelineType.EXPENSE_EDITED,
                TimelineService.TimelineType.RECURRING_CONFIRMED, TimelineService.TimelineType.MONTH_CLOSING);
        assertThat(items).allSatisfy(e -> {
            assertThat(e.occurredAt()).isEqualTo(LocalDate.of(2026, 12, 9));
            assertThat(e.authorId()).isNull();
        });
        TimelineService.TimelineEvent del = items.get(0);
        assertThat(del.type()).isEqualTo(TimelineService.TimelineType.EXPENSE_DELETED);
        assertThat(del.amount()).isEqualTo(Money.brl("52.00"));
        assertThat(del.description()).isEqualTo("Cinema");
        assertThat(del.entryId()).isEqualTo(ENTRY);
        assertThat(del.summary()).isNull();
        TimelineService.TimelineEvent rec = items.stream().filter(e -> e.type() == TimelineService.TimelineType.RECURRING_CONFIRMED).findFirst().orElseThrow();
        assertThat(rec.id()).isEqualTo(occurrence);
        assertThat(rec.amount()).isEqualTo(Money.brl("125.00"));
        TimelineService.TimelineEvent closing = items.stream().filter(e -> e.type() == TimelineService.TimelineType.MONTH_CLOSING).findFirst().orElseThrow();
        assertThat(closing.amount()).isNull();
        assertThat(closing.description()).isEqualTo("2026-11");
        assertThat(service.timeline(FROM, TO, "MONTH_CLOSING", null, null, null, 20).items().get(0).id()).isEqualTo(closing.id());
    }

    @Test
    void typesAndAuthorTurnOffSystemSourcesWithoutQueryingThem() {
        service.timeline(FROM, TO, "EXPENSE,INCOME", null, null, null, 20);
        service.timeline(FROM, TO, null, null, "OTHERS", null, 20);

        verifyNoInteractions(revisions, occurrences, acks);
        service.timeline(FROM, TO, "MONTH_CLOSING", null, "ME", null, 20);
        verify(acks).findTimeline(any(), any(), any(), anyBoolean(), anyString());
        verify(revisions, never()).findTimeline(any(), any());
        verify(occurrences, never()).findConfirmedTimeline(any(), any());
    }

    @Test
    void windowUsesSaoPauloDayBoundsAndCursorDay() {
        when(revisions.findTimeline(any(), any())).thenReturn(List.of(edit("1.00", "a", "2.00", "a", envelope, envelope)));
        TimelineService.TimelinePage first = service.timeline(FROM, TO, "EXPENSE_EDITED", "x", null, null, 1);

        org.mockito.ArgumentCaptor<TimelineWindow> captor = org.mockito.ArgumentCaptor.forClass(TimelineWindow.class);
        verify(revisions).findTimeline(any(), captor.capture());
        assertThat(captor.getValue().from()).isEqualTo(Instant.parse("2026-12-01T03:00:00Z"));
        assertThat(captor.getValue().to()).isEqualTo(Instant.parse("2027-01-01T03:00:00Z"));
        assertThat(captor.getValue().pattern()).isEqualTo("%x%");
        assertThat(captor.getValue().limit()).isEqualTo(2);
        assertThat(first.items()).hasSize(1);
    }

    @Test
    void monthClosingCursorIsAppliedInMemoryWithoutDuplicates() {
        when(acks.findTimeline(any(), any(), any(), anyBoolean(), anyString())).thenReturn(List.of(
                new MonthClosingAck(user, "2026-11", T0.plusSeconds(200)),
                new MonthClosingAck(user, "2026-10", T0.plusSeconds(100)),
                new MonthClosingAck(user, "2026-09", T0)));

        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            TimelineService.TimelinePage page = service.timeline(FROM, TO, "MONTH_CLOSING", null, null, cursor, 2);
            seen.addAll(descriptions(page));
            cursor = page.nextCursor();
        } while (cursor != null);

        assertThat(seen).containsExactly("2026-11", "2026-10", "2026-09");
    }

    @Test
    void mixedFeedKeepsSystemEventsOrderedWithExpensesByDay() {
        fakeSources();
        expense("2026-12-09", T0, "gasto de hoje");
        expense("2026-12-02", T0, "gasto antigo");
        when(revisions.findTimeline(any(), any())).thenReturn(List.of(
                new RevisionEvent(UUID.randomUUID(), ENTRY, "DELETE", Instant.parse("2026-12-05T15:00:00Z"), new BigDecimal("5.00"),
                        "excluído", new BigDecimal("5.00"), "excluído", envelope, envelope)));

        assertThat(descriptions(service.timeline(FROM, TO, null, null, null, null, 20)))
                .containsExactly("gasto de hoje", "excluído", "gasto antigo");
    }

    @Test
    void firstPageTotalsCoverTheWholePeriodWithBalanceIncomeMinusExpenses() {
        fakeSources();
        expense("2026-12-09", T0, "Mercado");
        when(entries.sumHistory(user, FROM, TO, new HistoryFilter(null, null, AuthorFilter.ANY))).thenReturn(new BigDecimal("120.90"));
        when(incomes.extraTotal(user, FROM, TO, null)).thenReturn(Money.brl("1200.00"));

        TimelineService.TimelineTotals totals = service.timeline(FROM, TO, null, null, null, null, 1).totals();

        assertThat(totals).isEqualTo(new TimelineService.TimelineTotals(Money.brl("1200.00"), Money.brl("120.90"), Money.brl("1079.10")));
    }

    @Test
    void negativeBalanceKeepsTwoDecimals() {
        when(entries.sumHistory(user, FROM, TO, new HistoryFilter(null, null, AuthorFilter.ANY))).thenReturn(new BigDecimal("12.30"));

        assertThat(service.timeline(FROM, TO, null, null, null, null, 20).totals().balance().toPlainString()).isEqualTo("-12.30");
    }

    @Test
    void totalsRespectTypesQueryAndSystemEventsDoNotSum() {
        when(entries.sumHistory(user, FROM, TO, new HistoryFilter("%farmácia%", null, AuthorFilter.ANY))).thenReturn(new BigDecimal("35.90"));

        TimelineService.TimelineTotals totals = service.timeline(FROM, TO, "EXPENSE", "farmácia", null, null, 20).totals();
        TimelineService.TimelineTotals system = service.timeline(FROM, TO, "EXPENSE_EDITED,EXPENSE_DELETED", null, null, null, 20).totals();

        assertThat(totals).isEqualTo(new TimelineService.TimelineTotals(Money.zero(), Money.brl("35.90"), Money.brl("-35.90")));
        assertThat(system).isEqualTo(new TimelineService.TimelineTotals(Money.zero(), Money.zero(), Money.zero()));
        verify(incomes, never()).extraTotal(any(), any(), any(), any());
    }

    @Test
    void authorOthersZeroesIncomeAndFiltersExpensesByAuthor() {
        when(entries.sumHistory(user, FROM, TO, new HistoryFilter(null, null, AuthorFilter.OTHERS))).thenReturn(new BigDecimal("20.00"));

        TimelineService.TimelineTotals totals = service.timeline(FROM, TO, null, null, "OTHERS", null, 20).totals();

        assertThat(totals.income()).isEqualTo(Money.zero());
        assertThat(totals.expenses()).isEqualTo(Money.brl("20.00"));
        verify(incomes, never()).extraTotal(any(), any(), any(), any());
    }

    @Test
    void emptyPeriodHasZeroTotalsAndLaterPagesHaveNone() {
        fakeSources();
        expense("2026-12-09", T0, "a");
        expense("2026-12-08", T0, "b");
        TimelineService.TimelinePage first = service.timeline(FROM, TO, null, null, null, null, 1);

        assertThat(service.timeline(FROM, TO, "INCOME", null, null, null, 20).totals().balance()).isEqualTo(Money.zero());
        assertThat(service.timeline(FROM, TO, null, null, null, first.nextCursor(), 1).totals()).isNull();
        verify(entries, times(1)).sumHistory(any(), any(), any(), any(HistoryFilter.class));
    }
}
