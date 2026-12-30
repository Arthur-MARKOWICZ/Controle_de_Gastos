package br.com.controlegastos.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.AllocationExceedsIncomeException;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopePurpose;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.income.application.IncomeSnapshot;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.ledger.domain.MonthClosingAck;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.ledger.infrastructure.MonthClosingAckRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MonthClosingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-03T15:00:00Z");
    private static final Instant CREATED = Instant.parse("2026-01-10T12:00:00Z");
    private static final YearMonth CLOSED = YearMonth.of(2026, 11);

    @Mock EnvelopeService envelopes;
    @Mock LedgerService ledger;
    @Mock LedgerEntryRepository entries;
    @Mock MonthClosingAckRepository acks;
    @Mock AuthenticationService authentication;
    @Mock IncomeQuery incomes;

    private final UUID owner = UUID.randomUUID();
    private final UUID participant = UUID.randomUUID();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private MonthClosingService service;

    @BeforeEach
    void setUp() {
        service = new MonthClosingService(envelopes, ledger, entries, acks, authentication, incomes, clock);
        org.mockito.Mockito.lenient().when(incomes.extraTotal(any(), any())).thenReturn(Money.zero());
    }

    @Test
    @DisplayName("UNALLOCATED_INCOME soma as rendas extras da competência fechada")
    void unallocatedIncomeIncludesExtraIncome() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope only = owned("Tudo", EnvelopePurpose.LIMIT, "4900.00");
        stubOwnedActive(List.of(only));
        when(incomes.findEffective(owner, CLOSED))
                .thenReturn(Optional.of(new IncomeSnapshot(Money.brl("5000.00"), CLOSED, CREATED)));
        when(incomes.extraTotal(owner, CLOSED)).thenReturn(Money.brl("800.00"));
        when(ledger.provisionFor(only, CLOSED)).thenReturn(Money.brl("4900.00"));
        stubEmptyMonthSums(only);
        stubAvailable(only, "4900.00");
        stubHistorySummary("5800.00", "0.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(signal(closing, MonthClosingSignalKind.UNALLOCATED_INCOME).amount().toPlainString())
                .isEqualTo("900.00");
        assertThat(closing.summary().income().toPlainString()).isEqualTo("5800.00");
    }

    @Test
    @DisplayName("Primeiro dia do mês em America/Sao_Paulo fecha o mês anterior")
    void defaultClosedMonthUsesSaoPauloCalendar() {
        MonthClosingService firstDay = new MonthClosingService(envelopes, ledger, entries, acks, authentication,
                incomes, Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC));
        // 02:00Z de 1/12 ainda é 30/11 em São Paulo: o mês fechado continua outubro.
        MonthClosingService lateNight = new MonthClosingService(envelopes, ledger, entries, acks, authentication,
                incomes, Clock.fixed(Instant.parse("2026-12-01T02:00:00Z"), ZoneOffset.UTC));

        assertThat(firstDay.defaultClosedMonth()).isEqualTo(YearMonth.of(2026, 11));
        assertThat(lateNight.defaultClosedMonth()).isEqualTo(YearMonth.of(2026, 10));
    }

    @Test
    @DisplayName("2.1 UNALLOCATED_INCOME positivo com string de duas casas")
    void unallocatedIncomePositive() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope lazer = owned("Lazer", EnvelopePurpose.LIMIT, "300.00");
        Envelope meta = owned("Investimentos", EnvelopePurpose.GOAL, "200.00");
        stubOwnedActive(List.of(lazer, meta));
        when(incomes.findEffective(owner, CLOSED))
                .thenReturn(Optional.of(new IncomeSnapshot(Money.brl("5000.00"), CLOSED, CREATED)));
        when(ledger.provisionFor(lazer, CLOSED)).thenReturn(Money.brl("300.00"));
        when(ledger.provisionFor(meta, CLOSED)).thenReturn(Money.brl("200.00"));
        stubEmptyMonthSums(lazer);
        when(entries.sumAmountBetween(meta.id(), LedgerKind.CONTRIBUTION, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(BigDecimal.ZERO);
        stubAvailable(lazer, "100.00");
        stubHistorySummary("5000.00", "0.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(closing.month()).isEqualTo(CLOSED);
        assertThat(closing.pending()).isTrue();
        assertThat(closing.summary().income().toPlainString()).isEqualTo("5000.00");
        assertThat(signal(closing, MonthClosingSignalKind.UNALLOCATED_INCOME).amount().toPlainString())
                .isEqualTo("4500.00");
    }

    @Test
    @DisplayName("2.1 UNALLOCATED_INCOME zero quando alocado ≥ renda")
    void unallocatedIncomeZeroWhenFullyAllocated() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope only = owned("Tudo", EnvelopePurpose.LIMIT, "5000.00");
        stubOwnedActive(List.of(only));
        when(incomes.findEffective(owner, CLOSED))
                .thenReturn(Optional.of(new IncomeSnapshot(Money.brl("5000.00"), CLOSED, CREATED)));
        when(ledger.provisionFor(only, CLOSED)).thenReturn(Money.brl("5000.00"));
        stubEmptyMonthSums(only);
        stubAvailable(only, "5000.00");
        stubHistorySummary("5000.00", "0.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(closing.signals()).noneMatch(s -> s.kind() == MonthClosingSignalKind.UNALLOCATED_INCOME);
    }

    @Test
    @DisplayName("2.1 LIMIT_UNUSED positivo e ausente quando totalmente gasto")
    void limitUnusedPositiveAndAbsentWhenFullySpent() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope lazer = owned("Lazer", EnvelopePurpose.LIMIT, "300.00");
        Envelope gasto = owned("Mercado", EnvelopePurpose.LIMIT, "300.00");
        Envelope fixo = owned("Aluguel", EnvelopePurpose.FIXED, "1000.00");
        stubOwnedActive(List.of(lazer, gasto, fixo));
        when(incomes.findEffective(owner, CLOSED)).thenReturn(Optional.empty());
        when(ledger.provisionFor(any(), eq(CLOSED))).thenAnswer(inv -> ((Envelope) inv.getArgument(0)).baseAmount());
        when(entries.sumAmountBetween(lazer.id(), LedgerKind.CONTRIBUTION, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(BigDecimal.ZERO);
        when(entries.sumAmountBetween(lazer.id(), LedgerKind.EXPENSE, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(new BigDecimal("200.00"));
        when(entries.sumAmountBetween(gasto.id(), LedgerKind.CONTRIBUTION, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(BigDecimal.ZERO);
        when(entries.sumAmountBetween(gasto.id(), LedgerKind.EXPENSE, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(new BigDecimal("300.00"));
        stubAvailable(lazer, "100.00");
        stubAvailable(gasto, "0.00");
        stubAvailable(fixo, "1000.00");
        stubHistorySummary("0.00", "500.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(signal(closing, MonthClosingSignalKind.LIMIT_UNUSED, "Lazer").amount().toPlainString())
                .isEqualTo("100.00");
        assertThat(closing.signals()).noneMatch(s ->
                s.kind() == MonthClosingSignalKind.LIMIT_UNUSED && "Mercado".equals(s.name()));
        assertThat(closing.signals()).noneMatch(s ->
                s.kind() == MonthClosingSignalKind.LIMIT_UNUSED && "Aluguel".equals(s.name()));
    }

    @Test
    @DisplayName("2.1 GOAL_UNDERFUNDED positivo")
    void goalUnderfundedPositive() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope meta = owned("Investimentos", EnvelopePurpose.GOAL, "200.00");
        stubOwnedActive(List.of(meta));
        when(incomes.findEffective(owner, CLOSED)).thenReturn(Optional.empty());
        when(ledger.provisionFor(meta, CLOSED)).thenReturn(Money.brl("200.00"));
        when(entries.sumAmountBetween(meta.id(), LedgerKind.CONTRIBUTION, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(new BigDecimal("50.00"));
        stubHistorySummary("0.00", "0.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(signal(closing, MonthClosingSignalKind.GOAL_UNDERFUNDED, "Investimentos")
                .amount().toPlainString()).isEqualTo("150.00");
    }

    @Test
    @DisplayName("2.2 overrun LIMIT/FIXED negativos; GOAL fora")
    void overrunsOnlyLimitAndFixedNegative() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope combustivel = owned("Combustível", EnvelopePurpose.LIMIT, "100.00");
        Envelope aluguel = owned("Aluguel", EnvelopePurpose.FIXED, "1500.00");
        Envelope meta = owned("Investimentos", EnvelopePurpose.GOAL, "200.00");
        stubOwnedActive(List.of(combustivel, aluguel, meta));
        when(incomes.findEffective(owner, CLOSED)).thenReturn(Optional.empty());
        when(ledger.provisionFor(any(), eq(CLOSED))).thenAnswer(inv -> ((Envelope) inv.getArgument(0)).baseAmount());
        stubEmptyMonthSums(combustivel);
        when(entries.sumAmountBetween(meta.id(), LedgerKind.CONTRIBUTION, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(BigDecimal.ZERO);
        stubAvailable(combustivel, "-35.10");
        stubAvailable(aluguel, "-10.00");
        stubHistorySummary("0.00", "0.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(closing.overruns()).extracting(MonthClosing.Overrun::name)
                .containsExactlyInAnyOrder("Combustível", "Aluguel");
        assertThat(closing.overruns()).filteredOn(o -> o.name().equals("Combustível"))
                .first().extracting(o -> o.amount().toPlainString()).isEqualTo("-35.10");
        assertThat(closing.overruns()).noneMatch(o -> o.name().equals("Investimentos"));
    }

    @Test
    @DisplayName("2.3 ack idempotente sem CONTRIBUTION nem mudança de base")
    void ackWithoutActionsDoesNotMutateLedger() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope lazer = owned("Lazer", EnvelopePurpose.LIMIT, "300.00");
        when(envelopes.listVisibleIncludingArchived()).thenReturn(List.of(lazer));
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        service.acknowledge(CLOSED);

        ArgumentCaptor<MonthClosingAck> captor = ArgumentCaptor.forClass(MonthClosingAck.class);
        verify(acks).save(captor.capture());
        assertThat(captor.getValue().ownerId()).isEqualTo(owner);
        assertThat(captor.getValue().month()).isEqualTo("2026-11");
        verify(ledger, never()).register(any(), any(), any(), any(), any());
        verify(envelopes, never()).update(any(), any(Long.class), any(), any(), any(), any(), any());

        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(true);
        service.acknowledge(CLOSED);
        verify(acks).save(any());
    }

    @Test
    @DisplayName("2.3 pending false após ack")
    void pendingFalseAfterAck() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope lazer = owned("Lazer", EnvelopePurpose.LIMIT, "300.00");
        stubOwnedActive(List.of(lazer));
        when(incomes.findEffective(owner, CLOSED)).thenReturn(Optional.empty());
        when(ledger.provisionFor(lazer, CLOSED)).thenReturn(Money.brl("300.00"));
        stubEmptyMonthSums(lazer);
        stubAvailable(lazer, "300.00");
        stubHistorySummary("0.00", "0.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(true);

        assertThat(service.getClosing(CLOSED).pending()).isFalse();
    }

    @Test
    @DisplayName("2.4 aporte pontual CONTRIBUTION no mês novo e ack implícito")
    void contributionActionInNewMonthAndImplicitAck() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope meta = owned("Investimentos", EnvelopePurpose.GOAL, "200.00");
        when(envelopes.listVisibleIncludingArchived()).thenReturn(List.of(meta));
        when(envelopes.getVisible(meta.id())).thenReturn(meta);
        when(ledger.register(eq(meta.id()), eq(LedgerKind.CONTRIBUTION), eq(Money.brl("100.00")),
                eq(LocalDate.of(2026, 12, 3)), eq("Fechamento do mês 2026-11")))
                .thenReturn(new LedgerService.Registration(
                        LedgerEntry.contribution(meta.id(), owner, owner, Money.brl("100.00"),
                                LocalDate.of(2026, 12, 3), "Fechamento do mês 2026-11", NOW),
                        false));

        service.applyActions(CLOSED, List.of(new MonthClosingContribution(meta.id(), Money.brl("100.00"))), List.of());

        verify(ledger).register(meta.id(), LedgerKind.CONTRIBUTION, Money.brl("100.00"),
                LocalDate.of(2026, 12, 3), "Fechamento do mês 2026-11");
        verify(acks).save(any(MonthClosingAck.class));
    }

    @Test
    @DisplayName("2.4 aporte em LIMIT rejeitado com IllegalArgumentException")
    void contributionToLimitRejected() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope lazer = owned("Lazer", EnvelopePurpose.LIMIT, "300.00");
        when(envelopes.listVisibleIncludingArchived()).thenReturn(List.of(lazer));
        when(envelopes.getVisible(lazer.id())).thenReturn(lazer);

        assertThatThrownBy(() -> service.applyActions(CLOSED,
                List.of(new MonthClosingContribution(lazer.id(), Money.brl("50.00"))), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        verify(ledger, never()).register(any(), any(), any(), any(), any());
        verify(acks, never()).save(any());
    }

    @Test
    @DisplayName("2.5 ajuste de base dentro da renda")
    void baseAdjustmentWithinIncome() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope meta = owned("Investimentos", EnvelopePurpose.GOAL, "200.00");
        when(envelopes.listVisibleIncludingArchived()).thenReturn(List.of(meta));
        when(envelopes.getVisible(meta.id())).thenReturn(meta);
        when(envelopes.update(eq(meta.id()), eq(0L), eq(null), eq(null), eq(Money.brl("300.00")), eq(null), eq(null)))
                .thenReturn(meta);

        service.applyActions(CLOSED, List.of(),
                List.of(new MonthClosingBaseAdjustment(meta.id(), Money.brl("300.00"), 0L)));

        verify(envelopes).update(meta.id(), 0L, null, null, Money.brl("300.00"), null, null);
        verify(acks).save(any(MonthClosingAck.class));
    }

    @Test
    @DisplayName("2.5 soma de bases acima da renda rejeitada")
    void baseAdjustmentExceedingIncomeRejected() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope meta = owned("Investimentos", EnvelopePurpose.GOAL, "200.00");
        when(envelopes.listVisibleIncludingArchived()).thenReturn(List.of(meta));
        when(envelopes.getVisible(meta.id())).thenReturn(meta);
        when(envelopes.update(eq(meta.id()), eq(0L), eq(null), eq(null), eq(Money.brl("6000.00")), eq(null), eq(null)))
                .thenThrow(new AllocationExceedsIncomeException(Money.brl("1000.00")));

        assertThatThrownBy(() -> service.applyActions(CLOSED, List.of(),
                List.of(new MonthClosingBaseAdjustment(meta.id(), Money.brl("6000.00"), 0L))))
                .isInstanceOf(AllocationExceedsIncomeException.class);
        verify(acks, never()).save(any());
    }

    @Test
    @DisplayName("2.6 participante recebe fechamento vazio sem pending")
    void participantGetsEmptyNotPending() {
        when(authentication.currentUserId()).thenReturn(participant);
        Envelope shared = Envelope.create(owner, "Mercado", EnvelopePurpose.LIMIT, Money.brl("200.00"), CREATED);
        when(envelopes.listVisibleIncludingArchived()).thenReturn(List.of(shared));

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(closing.pending()).isFalse();
        assertThat(closing.signals()).isEmpty();
        assertThat(closing.overruns()).isEmpty();
        assertThat(closing.summary().income().toPlainString()).isEqualTo("0.00");
        assertThat(closing.summary().expenses().toPlainString()).isEqualTo("0.00");
        verify(incomes, never()).findEffective(any(), any());
    }

    @Test
    @DisplayName("2.6 mutação de terceiro/participante falha")
    void participantMutationForbidden() {
        when(authentication.currentUserId()).thenReturn(participant);
        Envelope shared = Envelope.create(owner, "Mercado", EnvelopePurpose.LIMIT, Money.brl("200.00"), CREATED);
        when(envelopes.listVisibleIncludingArchived()).thenReturn(List.of(shared));

        assertThatThrownBy(() -> service.acknowledge(CLOSED))
                .isInstanceOf(EnvelopeForbiddenException.class);
        assertThatThrownBy(() -> service.applyActions(CLOSED, List.of(), List.of()))
                .isInstanceOf(EnvelopeForbiddenException.class);
        verify(acks, never()).save(any());
    }

    @Test
    @DisplayName("mês padrão é o calendário anterior em America/Sao_Paulo")
    void defaultClosedMonthIsPrevious() {
        assertThat(service.defaultClosedMonth()).isEqualTo(YearMonth.of(2026, 11));
    }

    private Envelope owned(String name, EnvelopePurpose purpose, String base) {
        return Envelope.create(owner, name, purpose, Money.brl(base), CREATED);
    }

    private void stubOwnedActive(List<Envelope> owned) {
        when(envelopes.listVisibleIncludingArchived()).thenReturn(owned);
    }

    private void stubEmptyMonthSums(Envelope... envelopes) {
        for (Envelope envelope : envelopes) {
            when(entries.sumAmountBetween(envelope.id(), LedgerKind.CONTRIBUTION, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                    .thenReturn(BigDecimal.ZERO);
            when(entries.sumAmountBetween(envelope.id(), LedgerKind.EXPENSE, CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                    .thenReturn(BigDecimal.ZERO);
        }
    }

    private void stubAvailable(Envelope envelope, String amount) {
        when(ledger.availableFor(envelope, CLOSED)).thenReturn(Money.brl(amount));
    }

    @Test
    @DisplayName("viagem acima do planejado não gera sinal nem estouro")
    void travelNeverSignals() {
        when(authentication.currentUserId()).thenReturn(owner);
        Envelope trip = Envelope.createTravel(owner, "Europa", br.com.controlegastos.envelopes.domain.EnvelopeCurrency.EUR,
                Money.brl("100.00"), null, null, CREATED);
        stubOwnedActive(List.of(trip));
        when(incomes.findEffective(owner, CLOSED)).thenReturn(Optional.empty());
        when(ledger.provisionFor(trip, CLOSED)).thenReturn(Money.zero());
        stubHistorySummary("0.00", "0.00", "0.00");
        when(acks.existsByOwnerIdAndMonth(owner, "2026-11")).thenReturn(false);

        MonthClosing closing = service.getClosing(CLOSED);

        assertThat(closing.signals()).isEmpty();
        assertThat(closing.overruns()).isEmpty();
        verify(ledger, never()).availableFor(trip, CLOSED);
    }

    private void stubHistorySummary(String income, String expenses, String applied) {
        Money incomeM = Money.brl(income);
        Money expensesM = Money.brl(expenses);
        Money appliedM = Money.brl(applied);
        Money net = incomeM.subtract(expensesM).subtract(appliedM);
        when(ledger.historySummary(CLOSED.atDay(1), CLOSED.atEndOfMonth()))
                .thenReturn(new LedgerService.HistorySummary(
                        incomeM, expensesM, appliedM, net, Money.zero(), List.of(), List.of()));
    }

    private MonthClosing.Signal signal(MonthClosing closing, MonthClosingSignalKind kind) {
        return closing.signals().stream().filter(s -> s.kind() == kind).findFirst()
                .orElseThrow(() -> new AssertionError("sinal ausente: " + kind));
    }

    private MonthClosing.Signal signal(MonthClosing closing, MonthClosingSignalKind kind, String name) {
        return closing.signals().stream()
                .filter(s -> s.kind() == kind && name.equals(s.name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("sinal ausente: " + kind + " " + name));
    }
}
