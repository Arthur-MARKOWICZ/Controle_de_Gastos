package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopePurpose;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.ledger.domain.MonthClosingAck;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.ledger.infrastructure.MonthClosingAckRepository;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonthClosingService {

    public static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");

    private static final Set<EnvelopePurpose> CONTRIBUTION_TARGETS = EnumSet.of(
            EnvelopePurpose.GOAL, EnvelopePurpose.SAVINGS_TARGET, EnvelopePurpose.ANNUAL_EXPENSE);

    private static final Set<EnvelopePurpose> OVERRUN_PURPOSES = EnumSet.of(
            EnvelopePurpose.LIMIT, EnvelopePurpose.FIXED);

    private final EnvelopeService envelopes;
    private final LedgerService ledger;
    private final LedgerEntryRepository entries;
    private final MonthClosingAckRepository acks;
    private final AuthenticationService authentication;
    private final IncomeQuery incomes;
    private final Clock clock;

    public MonthClosingService(EnvelopeService envelopes, LedgerService ledger, LedgerEntryRepository entries,
                               MonthClosingAckRepository acks, AuthenticationService authentication,
                               IncomeQuery incomes, Clock clock) {
        this.envelopes = envelopes;
        this.ledger = ledger;
        this.entries = entries;
        this.acks = acks;
        this.authentication = authentication;
        this.incomes = incomes;
        this.clock = clock;
    }

    public YearMonth defaultClosedMonth() {
        return YearMonth.now(clock.withZone(BUSINESS_ZONE)).minusMonths(1);
    }

    @Transactional(readOnly = true)
    public MonthClosing getClosing(YearMonth month) {
        YearMonth closed = month == null ? defaultClosedMonth() : month;
        UUID userId = authentication.currentUserId();
        List<Envelope> owned = ownedEnvelopes(userId);
        if (owned.isEmpty()) {
            return MonthClosing.empty(closed);
        }

        // Verbas do negócio mantidas separadas (próprias ou compartilhadas comigo) ficam fora do fechamento.
        Set<UUID> outside = envelopes.listVisibleIncludingArchived().stream()
                .filter(envelopes::isOutsidePersonalBudget).map(Envelope::id)
                .collect(java.util.stream.Collectors.toSet());
        List<Envelope> activeOwned = owned.stream()
                .filter(envelope -> !envelope.isArchived() && !outside.contains(envelope.id())).toList();
        Money income = incomes.findEffective(userId, closed).map(snapshot -> snapshot.amount()).orElse(Money.zero())
                .add(incomes.extraTotal(userId, closed));
        Money allocated = activeOwned.stream()
                .map(envelope -> ledger.provisionFor(envelope, closed))
                .reduce(Money.zero(), Money::add);
        List<MonthClosing.Signal> signals = new ArrayList<>();
        Money unallocated = floorAtZero(income.subtract(allocated));
        if (unallocated.compareTo(Money.zero()) > 0) {
            signals.add(new MonthClosing.Signal(MonthClosingSignalKind.UNALLOCATED_INCOME, null, null, unallocated));
        }

        List<MonthClosing.Overrun> overruns = new ArrayList<>();
        for (Envelope envelope : eligibleForMonth(activeOwned, closed)) {
            if (envelope.purpose() == EnvelopePurpose.LIMIT) {
                Money unused = limitUnused(envelope, closed);
                if (unused.compareTo(Money.zero()) > 0) {
                    signals.add(new MonthClosing.Signal(
                            MonthClosingSignalKind.LIMIT_UNUSED, envelope.id(), envelope.name(), unused));
                }
            }
            if (envelope.purpose() == EnvelopePurpose.GOAL) {
                Money shortfall = goalUnderfunded(envelope, closed);
                if (shortfall.compareTo(Money.zero()) > 0) {
                    signals.add(new MonthClosing.Signal(
                            MonthClosingSignalKind.GOAL_UNDERFUNDED, envelope.id(), envelope.name(), shortfall));
                }
            }
            if (OVERRUN_PURPOSES.contains(envelope.purpose())) {
                Money available = ledger.availableFor(envelope, closed);
                if (available.isNegative()) {
                    overruns.add(new MonthClosing.Overrun(
                            envelope.id(), envelope.name(), envelope.purpose(), available));
                }
            }
        }

        LedgerService.HistorySummary history = outside.isEmpty()
                ? ledger.historySummary(closed.atDay(1), closed.atEndOfMonth())
                : ledger.historySummary(closed.atDay(1), closed.atEndOfMonth(), outside);
        boolean pending = !acks.existsByOwnerIdAndMonth(userId, closed.toString());
        return new MonthClosing(
                closed,
                pending,
                new MonthClosing.Summary(history.income(), history.expenses(), history.applied(), history.netBalance()),
                signals,
                overruns);
    }

    @Transactional
    public void acknowledge(YearMonth month) {
        YearMonth closed = requireClosedMonth(month);
        UUID userId = authentication.currentUserId();
        requirePortfolioOwner(userId);
        saveAck(userId, closed);
    }

    @Transactional
    public void applyActions(YearMonth month, List<MonthClosingContribution> contributions,
                             List<MonthClosingBaseAdjustment> baseAdjustments) {
        YearMonth closed = requireClosedMonth(month);
        UUID userId = authentication.currentUserId();
        requirePortfolioOwner(userId);
        List<MonthClosingContribution> safeContributions = contributions == null ? List.of() : contributions;
        List<MonthClosingBaseAdjustment> safeAdjustments = baseAdjustments == null ? List.of() : baseAdjustments;

        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        String description = "Fechamento do mês " + closed;
        for (MonthClosingContribution contribution : safeContributions) {
            Objects.requireNonNull(contribution.envelopeId(), "envelopeId");
            Objects.requireNonNull(contribution.amount(), "amount");
            if (contribution.amount().compareTo(Money.zero()) <= 0) {
                throw new IllegalArgumentException("O aporte deve ser positivo");
            }
            Envelope envelope = envelopes.getVisible(contribution.envelopeId());
            if (!envelope.ownerId().equals(userId)) {
                throw new EnvelopeForbiddenException("Somente o proprietário pode aplicar ações de fechamento");
            }
            if (!CONTRIBUTION_TARGETS.contains(envelope.purpose())) {
                throw new IllegalArgumentException(
                        "Aporte de fechamento só é permitido em GOAL, SAVINGS_TARGET ou ANNUAL_EXPENSE");
            }
            ledger.register(envelope.id(), LedgerKind.CONTRIBUTION, contribution.amount(), today, description);
        }

        for (MonthClosingBaseAdjustment adjustment : safeAdjustments) {
            Objects.requireNonNull(adjustment.envelopeId(), "envelopeId");
            Objects.requireNonNull(adjustment.newBaseAmount(), "newBaseAmount");
            if (adjustment.newBaseAmount().isNegative()) {
                throw new IllegalArgumentException("O valor-base não pode ser negativo");
            }
            Envelope envelope = envelopes.getVisible(adjustment.envelopeId());
            if (!envelope.ownerId().equals(userId)) {
                throw new EnvelopeForbiddenException("Somente o proprietário pode aplicar ações de fechamento");
            }
            envelopes.update(envelope.id(), adjustment.version(), null, null, adjustment.newBaseAmount(), null, null);
        }

        saveAck(userId, closed);
    }

    private Money limitUnused(Envelope envelope, YearMonth month) {
        Money capacity = ledger.provisionFor(envelope, month).add(monthTotal(envelope.id(), LedgerKind.CONTRIBUTION, month));
        Money spent = monthTotal(envelope.id(), LedgerKind.EXPENSE, month);
        return floorAtZero(capacity.subtract(spent));
    }

    private Money goalUnderfunded(Envelope envelope, YearMonth month) {
        Money planned = ledger.provisionFor(envelope, month);
        Money contributed = monthTotal(envelope.id(), LedgerKind.CONTRIBUTION, month);
        return floorAtZero(planned.subtract(contributed));
    }

    private Money monthTotal(UUID envelopeId, LedgerKind kind, YearMonth month) {
        BigDecimal raw = entries.sumAmountBetween(envelopeId, kind, month.atDay(1), month.atEndOfMonth());
        return raw == null ? Money.zero() : Money.brl(raw);
    }

    private static Money floorAtZero(Money value) {
        return value.compareTo(Money.zero()) > 0 ? value : Money.zero();
    }

    private List<Envelope> ownedEnvelopes(UUID userId) {
        return envelopes.listVisibleIncludingArchived().stream()
                .filter(envelope -> envelope.ownerId().equals(userId))
                .toList();
    }

    private List<Envelope> eligibleForMonth(List<Envelope> ownedActive, YearMonth month) {
        return ownedActive.stream()
                .filter(envelope -> !YearMonth.from(envelope.createdAt().atZone(BUSINESS_ZONE)).isAfter(month))
                .toList();
    }

    private void requirePortfolioOwner(UUID userId) {
        if (ownedEnvelopes(userId).isEmpty()) {
            throw new EnvelopeForbiddenException("Somente o titular pode operar o fechamento do mês");
        }
    }

    private void saveAck(UUID ownerId, YearMonth month) {
        String key = month.toString();
        if (acks.existsByOwnerIdAndMonth(ownerId, key)) {
            return;
        }
        acks.save(new MonthClosingAck(ownerId, key, clock.instant()));
    }

    private YearMonth requireClosedMonth(YearMonth month) {
        return Objects.requireNonNull(month, "month");
    }
}
