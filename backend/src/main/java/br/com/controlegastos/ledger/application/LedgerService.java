package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.TravelPlanChangedEvent;
import br.com.controlegastos.envelopes.application.CurrencyMismatchException;
import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeNotFoundException;
import br.com.controlegastos.envelopes.application.AvailableBalanceQuery;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.envelopes.domain.AnnualExpenseInstallment;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.domain.LedgerEntryRevision;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.ledger.domain.LedgerRevisionAction;
import br.com.controlegastos.ledger.events.EnvelopeBalanceTransitioned;
import br.com.controlegastos.ledger.events.ExpenseRecorded;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRevisionRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerService implements LedgerReportingQuery, TravelReportingQuery, AvailableBalanceQuery {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private final EnvelopeService envelopes;
    private final LedgerEntryRepository entries;
    private final LedgerEntryRevisionRepository revisions;
    private final AuthenticationService authentication;
    private final Clock clock;
    private final IncomeQuery incomes;
    private final ApplicationEventPublisher events;
    // ObjectProvider: o gate (sharing) depende de leituras do ledger; resolvido só na hora de registrar.
    private org.springframework.beans.factory.ObjectProvider<ExpenseGate> expenseGate;

    @org.springframework.beans.factory.annotation.Autowired
    void setExpenseGate(org.springframework.beans.factory.ObjectProvider<ExpenseGate> expenseGate) {
        this.expenseGate = expenseGate;
    }

    public LedgerService(EnvelopeService envelopes, LedgerEntryRepository entries,
                         LedgerEntryRevisionRepository revisions,
                         AuthenticationService authentication, Clock clock, IncomeQuery incomes,
                         ApplicationEventPublisher events) {
        this.envelopes = envelopes;
        this.entries = entries;
        this.revisions = revisions;
        this.authentication = authentication;
        this.clock = clock;
        this.incomes = incomes;
        this.events = events;
    }

    /** Valor em BRL. */
    @Transactional
    public Registration register(UUID envelopeId, LedgerKind kind, Money amount, LocalDate occurredAt, String description) {
        return register(envelopeId, kind, amount, EnvelopeCurrency.BRL, occurredAt, description);
    }

    @Transactional
    public Registration register(UUID envelopeId, LedgerKind kind, Money amount, EnvelopeCurrency currency,
                                 LocalDate occurredAt, String description) {
        envelopes.lockTravel(envelopeId);
        Envelope envelope = envelopes.getVisible(envelopeId);
        UUID userId = authentication.currentUserId();
        // Authorization: EXPENSE allowed for owner or participant, CONTRIBUTION only owner
        if (kind == LedgerKind.CONTRIBUTION) {
            if (!envelope.ownerId().equals(userId)) {
                throw new EnvelopeForbiddenException("Somente o proprietário pode fazer aportes");
            }
        }

        if (envelope.isTravel() && kind != LedgerKind.EXPENSE) {
            throw new IllegalArgumentException("Viagem aceita só gastos");
        }
        if (amount == null) throw new IllegalArgumentException("O valor é obrigatório");
        requireCurrency(envelope, currency);
        if (occurredAt == null) throw new IllegalArgumentException("A data é obrigatória");
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (occurredAt.isAfter(today.plusDays(1))) {
            throw new IllegalArgumentException("A data não pode ser no futuro");
        }

        if (kind == LedgerKind.EXPENSE && !envelope.ownerId().equals(userId) && expenseGate != null) {
            var held = expenseGate.getObject().holdIfApprovalRequired(envelope, userId, amount, occurredAt, description);
            if (held.isPresent()) {
                return Registration.pending(held.get());
            }
        }
        return persist(envelope, userId, kind, amount, occurredAt, description, true, null);
    }

    /** Lança o gasto aprovado pelo dono em nome do solicitante; não passa pelo gate nem avisa o dono de novo. */
    @Transactional
    public Registration registerApproved(UUID envelopeId, UUID authorId, Money amount, LocalDate occurredAt,
                                         String description) {
        envelopes.lockTravel(envelopeId);
        return persist(envelopes.getVisible(envelopeId), authorId, LedgerKind.EXPENSE, amount, occurredAt,
                description, false, null);
    }

    /** Gasto importado em verba própria (quem chama valida a propriedade); guarda a impressão digital. */
    @Transactional
    void registerImported(Envelope envelope, Money amount, LocalDate occurredAt, String description,
                          String importFingerprint) {
        persist(envelope, envelope.ownerId(), LedgerKind.EXPENSE, amount, occurredAt, description, true,
                importFingerprint);
    }

    private Registration persist(Envelope envelope, UUID userId, LedgerKind kind, Money amount, LocalDate occurredAt,
                                 String description, boolean announce, String importFingerprint) {
        UUID envelopeId = envelope.id();
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        YearMonth balanceMonth = YearMonth.from(occurredAt);
        Money balanceBefore = availableFor(envelope, balanceMonth);
        Money availableBefore = envelope.isSavingsTarget() && kind == LedgerKind.CONTRIBUTION
                ? availableAt(envelope, today) : null;
        LedgerEntry entry = kind == LedgerKind.EXPENSE
                ? LedgerEntry.expense(envelopeId, envelope.ownerId(), userId, amount, occurredAt, description, now)
                : LedgerEntry.contribution(envelopeId, envelope.ownerId(), userId, amount, occurredAt, description, now);
        entry.importedAs(importFingerprint);
        LedgerEntry saved = entries.saveAndFlush(entry);
        boolean targetJustReached = false;
        if (availableBefore != null) {
            Money availableAfter = availableAt(envelope, today);
            if (availableBefore.amount().compareTo(envelope.targetAmount().amount()) < 0
                    && availableAfter.amount().compareTo(envelope.targetAmount().amount()) >= 0) {
                targetJustReached = envelope.recordTargetReached(now);
            }
        }
        notifyBalanceTransition(envelope, balanceMonth, balanceBefore);
        if (kind == LedgerKind.EXPENSE && announce) {
            events.publishEvent(new ExpenseRecorded(saved.id(), envelope.id(), envelope.name(),
                    envelope.purpose().name(), balanceMonth, envelope.ownerId(), userId));
        }
        return new Registration(saved, targetJustReached);
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntry> list(UUID envelopeId, LedgerKind kind, YearMonth month, int page, int size) {
        envelopes.getVisible(envelopeId);
        UUID userId = authentication.currentUserId();
        // Dependente lê só os próprios lançamentos (ADR-0041).
        UUID onlyAuthor = envelopes.isDependent(envelopeId, userId) ? userId : null;
        LocalDate monthStart = null;
        LocalDate monthEnd = null;
        if (month != null) {
            monthStart = month.atDay(1);
            monthEnd = month.atEndOfMonth();
        }
        return entries.findFiltered(envelopeId, kind, monthStart, monthEnd, onlyAuthor, PageRequest.of(page, size));
    }

    @Transactional(readOnly = true)
    @Override
    public Money availableFor(Envelope envelope, YearMonth month) {
        return availableAt(envelope, month.atEndOfMonth());
    }

    @Transactional(readOnly = true)
    public GoalProgress goalProgressFor(Envelope envelope, YearMonth month) {
        if (envelope == null || envelope.purpose() != br.com.controlegastos.envelopes.domain.EnvelopePurpose.GOAL) {
            throw new IllegalArgumentException("O progresso acumulado é exclusivo de metas de aporte");
        }
        YearMonth creationMonth = YearMonth.from(envelope.createdAt().atZone(BUSINESS_ZONE));
        if (month.isBefore(creationMonth)) {
            return new GoalProgress(Money.zero(), Money.zero(), Money.zero(), 0);
        }

        YearMonth start = goalStart(envelope, creationMonth, month);
        long monthsCount = java.time.temporal.ChronoUnit.MONTHS.between(start, month) + 1;
        Money planned = repeated(envelope.baseAmount(), monthsCount);
        BigDecimal contributionsRaw = sumFrom(envelope, LedgerKind.CONTRIBUTION, start, creationMonth, month.atEndOfMonth());
        Money contributed = contributionsRaw == null ? Money.zero() : Money.brl(contributionsRaw);
        Money remaining = contributed.compareTo(planned) >= 0 ? Money.zero() : planned.subtract(contributed);
        int percent = planned.equals(Money.zero()) ? 0 : contributed.amount()
                .multiply(BigDecimal.valueOf(100))
                .divide(planned.amount(), 0, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(100))
                .intValueExact();
        return new GoalProgress(planned, contributed, remaining, percent);
    }

    @Transactional(readOnly = true)
    public Money availableAt(Envelope envelope, LocalDate until) {
        if (envelope == null || until == null) return Money.zero();
        if (envelope.isTravel()) {
            // Planejado menos gasto da viagem inteira, sem recorte de mês nem de data de criação (ADR-0056).
            return envelope.plannedAmount() == null ? Money.zero()
                    : envelope.plannedAmount().subtract(travelExpenses(envelope));
        }
        // If envelope created after requested month, no allocation yet
        YearMonth creationMonth = YearMonth.from(envelope.createdAt().atZone(BUSINESS_ZONE));
        YearMonth untilMonth = YearMonth.from(until);
        if (untilMonth.isBefore(creationMonth)) {
            return Money.zero();
        }
        LocalDate allocationUntil = until;
        if (envelope.archivedAt() != null) {
            LocalDate archivedOn = envelope.archivedAt().atZone(BUSINESS_ZONE).toLocalDate();
            if (archivedOn.isBefore(allocationUntil)) allocationUntil = archivedOn;
            if (envelope.resetsBalanceEachMonth() && untilMonth.isAfter(YearMonth.from(archivedOn))) {
                return Money.zero();
            }
        }
        if (envelope.resetsBalanceEachMonth()) {
            return monthlyAvailable(envelope, YearMonth.from(allocationUntil), allocationUntil);
        }
        YearMonth allocationMonth = YearMonth.from(allocationUntil);
        YearMonth start = goalStart(envelope, creationMonth, allocationMonth);
        long monthsCount = java.time.temporal.ChronoUnit.MONTHS.between(start, allocationMonth) + 1;
        Money baseTotal = envelope.isAnnualExpense()
                ? annualProvisionUntil(envelope, allocationUntil)
                : repeated(envelope.baseAmount(), monthsCount);
        BigDecimal expensesRaw = sumFrom(envelope, LedgerKind.EXPENSE, start, creationMonth, until);
        BigDecimal contributionsRaw = sumFrom(envelope, LedgerKind.CONTRIBUTION, start, creationMonth, until);
        Money expenses = expensesRaw == null ? Money.zero() : Money.brl(expensesRaw);
        Money contributions = contributionsRaw == null ? Money.zero() : Money.brl(contributionsRaw);
        return baseTotal.add(contributions).subtract(expenses);
    }

    private Money travelExpenses(Envelope travel) {
        return Money.brl(entries.sumExpenses(travel.id()));
    }

    /** Início da contagem da meta: o marco de reinício vale só para meses a partir dele; antes dele vale a criação. */
    private static YearMonth goalStart(Envelope envelope, YearMonth creationMonth, YearMonth queried) {
        YearMonth reset = envelope.purpose() == br.com.controlegastos.envelopes.domain.EnvelopePurpose.GOAL
                ? envelope.goalResetMonth() : null;
        return reset != null && !queried.isBefore(reset) && reset.isAfter(creationMonth) ? reset : creationMonth;
    }

    private BigDecimal sumFrom(Envelope envelope, LedgerKind kind, YearMonth start, YearMonth creationMonth, LocalDate until) {
        return start.equals(creationMonth)
                ? entries.sumAmountUpTo(envelope.id(), kind, until)
                : entries.sumAmountBetween(envelope.id(), kind, start.atDay(1), until);
    }

    /** Reinicia a meta no mês corrente (America/Sao_Paulo): só o titular, só GOAL, só com pendente positivo. */
    @Transactional
    public void resetGoal(UUID envelopeId) {
        Envelope envelope = envelopes.getVisible(envelopeId);
        if (!envelope.ownerId().equals(authentication.currentUserId())) {
            throw new EnvelopeForbiddenException("Somente o proprietário pode reiniciar a meta");
        }
        YearMonth month = YearMonth.now(clock.withZone(BUSINESS_ZONE));
        GoalProgress progress = goalProgressFor(envelope, month);
        Money pending = progress.plannedAmount().subtract(progress.contributedAmount());
        envelopes.resetGoal(envelope, month, pending, availableFor(envelope, month));
    }

    private Money monthlyAvailable(Envelope envelope, YearMonth month, LocalDate until) {
        LocalDate monthStart = month.atDay(1);
        BigDecimal expensesRaw = entries.sumAmountBetween(envelope.id(), LedgerKind.EXPENSE, monthStart, until);
        BigDecimal contributionsRaw = entries.sumAmountBetween(envelope.id(), LedgerKind.CONTRIBUTION, monthStart, until);
        Money expenses = expensesRaw == null ? Money.zero() : Money.brl(expensesRaw);
        Money contributions = contributionsRaw == null ? Money.zero() : Money.brl(contributionsRaw);
        return envelope.baseAmount().add(contributions).subtract(expenses);
    }

    @Transactional(readOnly = true)
    public Money provisionFor(Envelope envelope, YearMonth month) {
        if (!envelope.isAnnualExpense() || envelope.annualFundingMode() != br.com.controlegastos.envelopes.domain.AnnualExpenseFundingMode.MONTHLY) {
            return envelope.baseAmount();
        }
        return annualInstallmentsUntil(envelope, month.atEndOfMonth()).stream()
                .filter(installment -> installment.month().equals(month))
                .map(AnnualExpenseInstallment::amount)
                .reduce(Money.zero(), Money::add);
    }

    private Money annualProvisionUntil(Envelope envelope, LocalDate until) {
        return annualInstallmentsUntil(envelope, until).stream()
                .map(AnnualExpenseInstallment::amount)
                .reduce(Money.zero(), Money::add);
    }

    private List<AnnualExpenseInstallment> annualInstallmentsUntil(Envelope envelope, LocalDate until) {
        if (envelope.annualFundingMode() != br.com.controlegastos.envelopes.domain.AnnualExpenseFundingMode.MONTHLY) return List.of();
        LocalDate cycleStart = envelope.createdAt().atZone(BUSINESS_ZONE).toLocalDate();
        List<AnnualExpenseInstallment> all = new java.util.ArrayList<>();
        while (!cycleStart.isAfter(until)) {
            List<AnnualExpenseInstallment> cycle = envelope.annualExpensePlan().installmentsFrom(cycleStart);
            all.addAll(cycle.stream().filter(installment -> !installment.month().atEndOfMonth().isAfter(until)).toList());
            YearMonth lastMonth = cycle.getLast().month();
            cycleStart = lastMonth.plusMonths(1).atDay(1);
        }
        return all;
    }

    private Money repeated(Money amount, long times) {
        Money total = Money.zero();
        for (int i = 0; i < times; i++) total = total.add(amount);
        return total;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReportEnvelope> visibleEnvelopes() {
        UUID userId = authentication.currentUserId();
        // Dependente não recebe base, saldo nem meta de verba alguma (ADR-0041): fora dos relatórios.
        return envelopes.listVisibleIncludingArchived().stream()
                .filter(envelope -> envelope.countsInBrlTotals() && !envelopes.isDependent(envelope.id(), userId))
                .map(envelope -> new ReportEnvelope(envelope.id(), envelope.name(), envelope.purpose().name(),
                        envelope.baseAmount(), envelope.createdAt(), envelope.archivedAt(), envelope.wealthAllocation()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReportEntry> activeEntries(LocalDate from, LocalDate to) {
        UUID userId = authentication.currentUserId();
        return entries.findActiveVisibleEntries(userId, from, to).stream()
                .map(entry -> new ReportEntry(entry.envelopeId(), entry.kind().name(), entry.amount(), entry.occurredAt()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ForeignTravelTotal> foreignTravelTotals(LocalDate from, LocalDate to) {
        UUID userId = authentication.currentUserId();
        Map<UUID, Envelope> foreign = envelopes.listVisibleIncludingArchived().stream()
                .filter(envelope -> !envelope.countsInBrlTotals() && !envelopes.isDependent(envelope.id(), userId))
                .collect(java.util.stream.Collectors.toMap(Envelope::id, Function.identity()));
        Map<YearMonth, Map<UUID, Money>> totals = new java.util.TreeMap<>();
        for (LedgerEntry entry : entries.findActiveHistory(userId, from, to)) {
            if (!foreign.containsKey(entry.envelopeId())) continue;
            totals.computeIfAbsent(YearMonth.from(entry.occurredAt()), month -> new java.util.HashMap<>())
                    .merge(entry.envelopeId(), entry.amount(), Money::add);
        }
        return totals.entrySet().stream()
                .flatMap(month -> month.getValue().entrySet().stream().map(total -> {
                    Envelope envelope = foreign.get(total.getKey());
                    return new ForeignTravelTotal(month.getKey(), envelope.name(), envelope.currency(), total.getValue());
                }).sorted(java.util.Comparator.comparing(ForeignTravelTotal::envelopeName)
                        .thenComparing(ForeignTravelTotal::currency)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Money availableAt(UUID envelopeId, LocalDate until) {
        Envelope envelope = envelopes.listVisibleIncludingArchived().stream()
                .filter(candidate -> candidate.id().equals(envelopeId))
                .findFirst()
                .orElseThrow(() -> new EnvelopeNotFoundException(envelopeId));
        return availableAt(envelope, until);
    }

    @Transactional(readOnly = true)
    public HistoryPage history(LocalDate from, LocalDate to, boolean includeDeleted, int page, int size) {
        return history(from, to, includeDeleted, HistorySearch.NONE, page, size);
    }

    @Transactional(readOnly = true)
    public HistoryPage history(LocalDate from, LocalDate to, boolean includeDeleted, HistorySearch search, int page, int size) {
        validateHistoryRange(from, to, page, size);
        LedgerEntryRepository.HistoryFilter filter = historyFilter(search);
        UUID userId = authentication.currentUserId();
        Page<LedgerEntry> result = entries.findHistory(userId, from, to, includeDeleted, filter, PageRequest.of(page, size));
        Money matchedTotal = Money.brl(entries.sumHistory(userId, from, to, filter));
        Map<UUID, Envelope> envelopesById = envelopes.listVisibleIncludingArchived().stream()
                .collect(java.util.stream.Collectors.toMap(Envelope::id, Function.identity()));
        List<HistoryEntry> items = result.getContent().stream()
                .map(entry -> historyEntry(entry, envelopesById.get(entry.envelopeId()), userId))
                .toList();
        return new HistoryPage(items, result.getNumber(), result.getSize(), result.hasNext(), matchedTotal,
                currencyTotals(entries.sumForeignHistory(userId, from, to, filter)));
    }

    /** Linhas {@code [moeda, soma]} das consultas agrupadas por moeda. */
    static List<CurrencyTotal> currencyTotals(List<Object[]> rows) {
        return rows.stream()
                .map(row -> new CurrencyTotal(EnvelopeCurrency.valueOf((String) row[0]), Money.brl((BigDecimal) row[1])))
                .toList();
    }

    @Transactional(readOnly = true)
    public HistorySummary historySummary(LocalDate from, LocalDate to) {
        return historySummary(from, to, java.util.Set.of());
    }

    /** Ignora os gastos das verbas em {@code excluded}. */
    @Transactional(readOnly = true)
    public HistorySummary historySummary(LocalDate from, LocalDate to, java.util.Set<UUID> excluded) {
        validateHistoryRange(from, to, 0, 10);
        UUID userId = authentication.currentUserId();
        List<LedgerEntry> expenses = entries.findActiveHistory(userId, from, to);
        Map<UUID, Envelope> envelopesById = envelopes.listVisibleIncludingArchived().stream()
                .collect(java.util.stream.Collectors.toMap(Envelope::id, Function.identity()));

        Money consumption = Money.zero();
        Money applied = Money.zero();
        Money income = incomeForIntersectingMonths(userId, from, to);
        Map<YearMonth, Money> monthly = new java.util.TreeMap<>();
        Map<br.com.controlegastos.envelopes.domain.EnvelopePurpose, Money> byPurpose =
                new java.util.EnumMap<>(br.com.controlegastos.envelopes.domain.EnvelopePurpose.class);
        Map<String, Money> foreign = new java.util.TreeMap<>();
        for (LedgerEntry entry : expenses) {
            if (excluded.contains(entry.envelopeId())) continue;
            Envelope envelope = envelopesById.get(entry.envelopeId());
            if (envelope != null && !envelope.countsInBrlTotals()) {
                foreign.merge(envelope.currency().name(), entry.amount(), Money::add);
                continue;
            }
            if (envelope != null && envelope.wealthAllocation()) {
                applied = applied.add(entry.amount());
                continue;
            }
            consumption = consumption.add(entry.amount());
            monthly.merge(YearMonth.from(entry.occurredAt()), entry.amount(), Money::add);
            if (envelope != null) byPurpose.merge(envelope.purpose(), entry.amount(), Money::add);
        }

        // Verbas em que a pessoa é dependente não entram no saldo acumulado (ADR-0041), nem viagens: planejado
        // não é dinheiro guardado (ADR-0056).
        Money accumulated = envelopes.listVisibleIncludingArchived().stream()
                .filter(envelope -> !envelope.isTravel() && !envelopes.isDependent(envelope.id(), userId))
                .map(envelope -> availableAt(envelope, to))
                .reduce(Money.zero(), Money::add);
        List<MonthlyTotal> monthlyTotals = monthly.entrySet().stream()
                .map(total -> new MonthlyTotal(total.getKey(), total.getValue())).toList();
        List<PurposeTotal> purposeTotals = java.util.Arrays.stream(br.com.controlegastos.envelopes.domain.EnvelopePurpose.values())
                .map(purpose -> new PurposeTotal(purpose, byPurpose.getOrDefault(purpose, Money.zero())))
                .toList();
        Money netBalance = income.subtract(consumption).subtract(applied);
        return new HistorySummary(income, consumption, applied, netBalance, accumulated, monthlyTotals, purposeTotals,
                foreign.entrySet().stream()
                        .map(total -> new CurrencyTotal(EnvelopeCurrency.valueOf(total.getKey()), total.getValue()))
                        .toList());
    }

    /** Valor em BRL. */
    @Transactional
    public LedgerEntry editExpense(UUID entryId, UUID destinationEnvelopeId, Money amount, String description) {
        return editExpense(entryId, destinationEnvelopeId, amount, EnvelopeCurrency.BRL, description);
    }

    @Transactional
    public LedgerEntry editExpense(UUID entryId, UUID destinationEnvelopeId, Money amount, EnvelopeCurrency currency,
                                   String description) {
        // Gasto excluído logicamente não existe para edição (sem isso, o domínio lançaria erro interno).
        LedgerEntry entry = entries.findById(entryId).filter(candidate -> !candidate.isDeleted())
                .orElseThrow(() -> new LedgerEntryNotFoundException(entryId));
        UUID userId = authentication.currentUserId();
        requireAuthorOrOwner(entry, userId, "Somente o autor ou o proprietário da verba pode editar o gasto");
        envelopes.lockTravel(entry.envelopeId(), destinationEnvelopeId);
        Envelope destination = envelopes.getVisible(destinationEnvelopeId);
        if (!destination.ownerId().equals(entry.ownerId())) {
            throw new EnvelopeForbiddenException("Não é permitido mover o gasto para a verba de outro proprietário");
        }
        YearMonth month = YearMonth.from(entry.occurredAt());
        Envelope source = envelopes.getVisible(entry.envelopeId());
        requireCurrency(source, currency);
        requireCurrency(destination, currency);
        Money sourceBefore = availableFor(source, month);
        Money destinationBefore = destination.id().equals(source.id())
                ? sourceBefore
                : availableFor(destination, month);
        revisions.save(LedgerEntryRevision.captureBefore(entry, LedgerRevisionAction.EDIT, userId, clock.instant()));
        entry.edit(destination.id(), destination.ownerId(), amount, description);
        LedgerEntry saved = entries.saveAndFlush(entry);
        notifyBalanceTransition(source, month, sourceBefore);
        if (!destination.id().equals(source.id())) {
            notifyBalanceTransition(destination, month, destinationBefore);
        }
        return saved;
    }

    @Transactional
    public void deleteExpense(UUID entryId) {
        LedgerEntry entry = entries.findById(entryId).orElseThrow(() -> new LedgerEntryNotFoundException(entryId));
        UUID userId = authentication.currentUserId();
        requireAuthorOrOwner(entry, userId,
                "Somente o autor ou o proprietário da verba pode excluir o gasto");
        if (entry.isDeleted()) {
            return;
        }
        YearMonth month = YearMonth.from(entry.occurredAt());
        envelopes.lockTravel(entry.envelopeId());
        Envelope envelope = envelopes.getVisible(entry.envelopeId());
        Money before = availableFor(envelope, month);
        revisions.save(LedgerEntryRevision.captureBefore(entry, LedgerRevisionAction.DELETE, userId, clock.instant()));
        entry.delete(clock.instant());
        entries.saveAndFlush(entry);
        notifyBalanceTransition(envelope, month, before);
    }

    @Transactional(readOnly = true)
    public RevisionPage listRevisions(UUID entryId, int page, int size) {
        LedgerEntry entry = entries.findById(entryId).orElseThrow(() -> new LedgerEntryNotFoundException(entryId));
        UUID userId = authentication.currentUserId();
        if (!entry.ownerId().equals(userId)) {
            throw new EnvelopeForbiddenException("Somente o proprietário pode consultar o histórico de alterações");
        }
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Slice<LedgerEntryRevision> slice = revisions.findByLedgerEntryIdOrderByChangedAtDescIdDesc(
                entryId, PageRequest.of(safePage, safeSize));
        // Gasto só muda de verba na mesma moeda: a atual vale para todas as revisões.
        return new RevisionPage(slice.getContent(), safePage, safeSize, slice.hasNext(),
                currencyOf(entry.envelopeId()));
    }

    public record RevisionPage(List<LedgerEntryRevision> items, int page, int size, boolean hasNext,
                               EnvelopeCurrency currency) {
    }

    private EnvelopeCurrency currencyOf(UUID envelopeId) {
        return entries.currenciesOf(List.of(envelopeId)).getOrDefault(envelopeId, EnvelopeCurrency.BRL);
    }

    private static void requireCurrency(Envelope envelope, EnvelopeCurrency currency) {
        if (envelope.currency() != currency) throw new CurrencyMismatchException();
    }

    /** O planejado mudou: a viagem pode ter passado dele ou voltado para dentro. */
    @EventListener
    void onTravelPlanChanged(TravelPlanChangedEvent event) {
        Money previous = event.previousPlanned();
        boolean wasExceeded = previous != null && travelExpenses(event.travel()).compareTo(previous) > 0;
        publishTransition(event.travel(), null, wasExceeded, availableAt(event.travel(), LocalDate.EPOCH).isNegative());
    }

    private void notifyBalanceTransition(Envelope envelope, YearMonth month, Money before) {
        Money after = availableFor(envelope, month);
        // Verba de sistema tem base zero: saldo negativo é o normal, não um estouro de limite.
        if (envelope.isSystem()) return;
        publishTransition(envelope, month, before.isNegative(), after.isNegative());
    }

    private void publishTransition(Envelope envelope, YearMonth month, boolean wasNegative, boolean isNegative) {
        if (wasNegative == isNegative) return;
        // A viagem acumula entre meses: referência fixa, para gasto de outro mês resolver o mesmo alerta (ADR-0056).
        YearMonth reference = envelope.isTravel()
                ? YearMonth.from(envelope.createdAt().atZone(BUSINESS_ZONE)) : month;
        events.publishEvent(new EnvelopeBalanceTransitioned(envelope.ownerId(), envelope.id(), envelope.name(),
                envelope.purpose().name(), reference, wasNegative, isNegative));
    }

    private void requireAuthorOrOwner(LedgerEntry entry, UUID userId, String message) {
        if (!entry.authorId().equals(userId) && !entry.ownerId().equals(userId)) {
            throw new EnvelopeForbiddenException(message);
        }
    }

    private Money incomeForIntersectingMonths(UUID userId, LocalDate from, LocalDate to) {
        Money total = Money.zero();
        for (YearMonth month = YearMonth.from(from); !month.isAfter(YearMonth.from(to)); month = month.plusMonths(1)) {
            total = total.add(incomes.findEffective(userId, month).map(snapshot -> snapshot.amount()).orElse(Money.zero()))
                    .add(incomes.extraTotal(userId, month));
        }
        return total;
    }

    private HistoryEntry historyEntry(LedgerEntry entry, Envelope envelope, UUID userId) {
        if (envelope == null) throw new IllegalStateException("A verba do lançamento não está disponível");
        String role = envelope.ownerId().equals(userId) ? "OWNER" : "PARTICIPANT";
        return new HistoryEntry(entry, envelope.name(), envelope.purpose(), role, envelope.currency());
    }

    private static final int MAX_SEARCH_LENGTH = 140;

    /** Padrão LIKE (minúsculas, curingas escapados) da busca textual, ou nulo se vazia; máximo 140 caracteres. */
    static String searchPattern(String raw) {
        String query = raw == null ? "" : raw.strip();
        if (query.length() > MAX_SEARCH_LENGTH) {
            throw new IllegalArgumentException("A busca deve ter no máximo 140 caracteres");
        }
        return query.isEmpty() ? null : "%" + escapeLike(query.toLowerCase(java.util.Locale.ROOT)) + "%";
    }

    private LedgerEntryRepository.HistoryFilter historyFilter(HistorySearch search) {
        String pattern = searchPattern(search.query());
        UUID envelopeId = null;
        if (search.envelopeId() != null && !search.envelopeId().isBlank()) {
            try {
                envelopeId = UUID.fromString(search.envelopeId().strip());
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("envelopeId inválido");
            }
        }
        LedgerEntryRepository.AuthorFilter author = LedgerEntryRepository.AuthorFilter.ANY;
        if (search.author() != null && !search.author().isBlank()) {
            try {
                author = LedgerEntryRepository.AuthorFilter.valueOf(search.author().strip());
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("author deve ser ME ou OTHERS");
            }
            if (author == LedgerEntryRepository.AuthorFilter.ANY) {
                throw new IllegalArgumentException("author deve ser ME ou OTHERS");
            }
        }
        return new LedgerEntryRepository.HistoryFilter(pattern, envelopeId, author);
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private void validateHistoryRange(LocalDate from, LocalDate to, int page, int size) {
        if (from == null || to == null || from.isAfter(to)) throw new IllegalArgumentException("Intervalo de datas inválido");
        if (page < 0 || size < 1 || size > 100) throw new IllegalArgumentException("Paginação inválida");
    }

    public record HistoryEntry(LedgerEntry entry, String envelopeName,
                               br.com.controlegastos.envelopes.domain.EnvelopePurpose purpose, String role,
                               EnvelopeCurrency currency) { }
    public record HistoryPage(List<HistoryEntry> items, int page, int size, boolean hasNext, Money matchedTotal,
                              List<CurrencyTotal> foreignTotals) { }

    /** Soma em uma moeda diferente de BRL. */
    public record CurrencyTotal(EnvelopeCurrency currency, Money amount) { }

    /** Filtros opcionais do histórico como chegam da borda; vazios ou nulos não filtram. */
    public record HistorySearch(String query, String envelopeId, String author) {
        public static final HistorySearch NONE = new HistorySearch(null, null, null);
    }
    public record MonthlyTotal(YearMonth month, Money amount) { }
    public record PurposeTotal(br.com.controlegastos.envelopes.domain.EnvelopePurpose purpose, Money amount) { }
    public record HistorySummary(Money income, Money expenses, Money applied, Money netBalance,
                                 Money accumulatedBalance, List<MonthlyTotal> monthlyTotals,
                                 List<PurposeTotal> purposeTotals, List<CurrencyTotal> foreignTotals) {
        /** Período sem gastos em outra moeda. */
        public HistorySummary(Money income, Money expenses, Money applied, Money netBalance, Money accumulatedBalance,
                              List<MonthlyTotal> monthlyTotals, List<PurposeTotal> purposeTotals) {
            this(income, expenses, applied, netBalance, accumulatedBalance, monthlyTotals, purposeTotals, List.of());
        }
    }
    /** {@code pendingId} não nulo: o gasto ficou pendente de aprovação e não há lançamento. */
    public record Registration(LedgerEntry entry, boolean targetJustReached, UUID pendingId) {
        public Registration(LedgerEntry entry, boolean targetJustReached) {
            this(entry, targetJustReached, null);
        }

        static Registration pending(UUID pendingId) {
            return new Registration(null, false, pendingId);
        }
    }
    public record GoalProgress(Money plannedAmount, Money contributedAmount, Money remainingAmount, int percent) { }
}
