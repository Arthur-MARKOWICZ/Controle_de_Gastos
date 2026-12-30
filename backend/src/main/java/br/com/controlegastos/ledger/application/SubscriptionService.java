package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.identity.application.PremiumAccess;
import br.com.controlegastos.identity.application.PremiumRequiredException;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.ledger.domain.OccurrenceStatus;
import br.com.controlegastos.ledger.domain.RecurringEntry;
import br.com.controlegastos.ledger.domain.RecurringOccurrence;
import br.com.controlegastos.ledger.domain.SubscriptionDetector;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.ledger.infrastructure.RecurringEntryRepository;
import br.com.controlegastos.ledger.infrastructure.RecurringOccurrenceRepository;
import br.com.controlegastos.ledger.infrastructure.RecurringOccurrenceRepository.LatestAmount;
import br.com.controlegastos.shared.money.Money;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Assinaturas, sugestões e contas do mês das verbas próprias (ADR-0043). */
@Service
public class SubscriptionService {

    private final EnvelopeService envelopes;
    private final AuthenticationService authentication;
    private final PremiumAccess premium;
    private final RecurringEntryService recurringEntries;
    private final RecurringEntryRepository entries;
    private final RecurringOccurrenceRepository occurrences;
    private final LedgerEntryRepository ledger;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public SubscriptionService(EnvelopeService envelopes, AuthenticationService authentication, PremiumAccess premium,
                               RecurringEntryService recurringEntries, RecurringEntryRepository entries,
                               RecurringOccurrenceRepository occurrences, LedgerEntryRepository ledger,
                               JdbcTemplate jdbc, Clock clock) {
        this.envelopes = envelopes;
        this.authentication = authentication;
        this.premium = premium;
        this.recurringEntries = recurringEntries;
        this.entries = entries;
        this.occurrences = occurrences;
        this.ledger = ledger;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record PriceIncrease(Money previousAmount, Money newAmount) {}

    public record Subscription(RecurringEntry entry, String envelopeName, LocalDate nextDueDate,
                               PriceIncrease priceIncrease) {}

    public record Subscriptions(Money monthlyTotal, List<Subscription> items) {}

    public record Suggestion(SubscriptionDetector.Candidate candidate, String envelopeName) {}

    public enum BillStatus { PAID, PENDING, SKIPPED, SCHEDULED }

    public record Bill(LocalDate date, String title, UUID envelopeId, String envelopeName, Money amount,
                       BillStatus status) {}

    private record Dismissal(UUID envelopeId, String key) {}

    @Transactional(readOnly = true)
    public Subscriptions list() {
        UUID userId = requireAccess();
        Map<UUID, Envelope> owned = owned(userId);
        Map<UUID, LatestAmount> latest = occurrences.findLatestAmounts(userId).stream()
                .collect(Collectors.toMap(LatestAmount::getRecurringEntryId, Function.identity()));
        LocalDate today = today();
        List<Subscription> items = expenses(owned).stream()
                .filter(entry -> !entry.isDeleted())
                .sorted(Comparator.comparingInt(RecurringEntry::dayOfMonth).thenComparing(RecurringEntry::createdAt))
                .map(entry -> new Subscription(entry, owned.get(entry.envelopeId()).name(),
                        nextDueDate(entry, today), priceIncrease(latest.get(entry.id()))))
                .toList();
        Money total = items.stream().map(Subscription::entry).filter(RecurringEntry::active)
                .map(RecurringEntry::amount).reduce(Money.zero(), Money::add);
        return new Subscriptions(total, items);
    }

    @Transactional(readOnly = true)
    public List<Suggestion> suggestions() {
        UUID userId = requireAccess();
        Map<UUID, Envelope> owned = owned(userId);
        return candidates(userId, owned).stream()
                .map(candidate -> new Suggestion(candidate, owned.get(candidate.envelopeId()).name()))
                .toList();
    }

    @Transactional
    public RecurringEntry accept(UUID envelopeId, String description, Money amount, int dayOfMonth) {
        UUID userId = requireAccess();
        recurringEntries.requireRecurringEnvelope(envelopeId);
        // Trava a verba: dois aceites simultâneos não criam duas recorrências.
        jdbc.queryForList("SELECT id FROM envelope WHERE id = ? FOR UPDATE", envelopeId);
        String key = SubscriptionDetector.descriptionKey(description);
        SubscriptionDetector.Candidate candidate = candidates(userId, owned(userId)).stream()
                .filter(c -> c.envelopeId().equals(envelopeId)
                        && SubscriptionDetector.descriptionKey(c.description()).equals(key))
                .findFirst()
                .orElseThrow(SuggestionNotFoundException::new);
        RecurringEntry entry = RecurringEntry.create(envelopeId, LedgerKind.EXPENSE, amount, dayOfMonth,
                candidate.description(), today(), clock.instant());
        entry.startAfter(YearMonth.from(candidate.lastChargeDate()));
        return entries.save(entry);
    }

    @Transactional
    public void dismiss(UUID envelopeId, String description) {
        requireAccess();
        recurringEntries.requireOwnedEnvelope(envelopeId);
        String key = SubscriptionDetector.descriptionKey(description);
        if (key.isEmpty() || key.length() > 140) {
            throw new IllegalArgumentException("A descrição deve ter até 140 caracteres");
        }
        jdbc.update("""
                INSERT INTO subscription_suggestion_dismissal (envelope_id, description_key, created_at)
                VALUES (?, ?, ?) ON CONFLICT DO NOTHING
                """, envelopeId, key, Timestamp.from(clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<Bill> calendar(YearMonth month) {
        UUID userId = requireAccess();
        Map<UUID, Envelope> owned = owned(userId);
        Map<UUID, RecurringOccurrence> generated = occurrences
                .findByEnvelopeIdInAndCompetence(owned.keySet(), month.atDay(1)).stream()
                .collect(Collectors.toMap(RecurringOccurrence::recurringEntryId, Function.identity()));
        Map<UUID, LedgerEntry> paid = ledger.findAllById(generated.values().stream()
                        .map(RecurringOccurrence::ledgerEntryId).filter(java.util.Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(LedgerEntry::id, Function.identity()));
        YearMonth current = YearMonth.from(today());
        List<Bill> bills = new ArrayList<>();
        for (RecurringEntry entry : expenses(owned)) {
            Envelope envelope = owned.get(entry.envelopeId());
            String title = entry.description() == null ? envelope.name() : entry.description();
            RecurringOccurrence occurrence = generated.get(entry.id());
            if (occurrence != null) {
                LedgerEntry payment = paid.get(occurrence.ledgerEntryId());
                BillStatus status = switch (occurrence.status()) {
                    case CONFIRMED -> payment.isDeleted() ? BillStatus.SKIPPED : BillStatus.PAID;
                    case PENDING -> BillStatus.PENDING;
                    case DISCARDED -> BillStatus.SKIPPED;
                };
                // Recorrência excluída só deixa no calendário o que foi pago.
                if (entry.isDeleted() && status != BillStatus.PAID) continue;
                bills.add(new Bill(occurrence.dueDate(), title, envelope.id(), envelope.name(),
                        status == BillStatus.PAID ? payment.amount() : occurrence.suggestedAmount(), status));
            } else if (entry.active() && !month.isBefore(current) && !month.isBefore(entry.firstCompetence())) {
                bills.add(new Bill(entry.schedule().dueDate(month), title, envelope.id(), envelope.name(),
                        entry.amount(), BillStatus.SCHEDULED));
            }
        }
        for (Envelope envelope : owned.values()) {
            if (!envelope.isAnnualExpense()) continue;
            LocalDate due = envelope.annualExpensePlan().nextDueDate(month.atDay(1));
            if (YearMonth.from(due).equals(month)) {
                bills.add(new Bill(due, envelope.name(), envelope.id(), envelope.name(), envelope.annualAmount(),
                        BillStatus.SCHEDULED));
            }
        }
        bills.sort(Comparator.comparing(Bill::date).thenComparing(Bill::title));
        return bills;
    }

    private UUID requireAccess() {
        UUID userId = authentication.currentUserId();
        if (!premium.isAllowed(userId)) throw new PremiumRequiredException();
        return userId;
    }

    private Map<UUID, Envelope> owned(UUID userId) {
        return envelopes.listVisible().stream()
                .filter(envelope -> envelope.isOwnedBy(userId) && !envelope.isArchived())
                .collect(Collectors.toMap(Envelope::id, Function.identity()));
    }

    private List<RecurringEntry> expenses(Map<UUID, Envelope> owned) {
        return entries.findByEnvelopeIdIn(owned.keySet()).stream()
                .filter(entry -> entry.kind() == LedgerKind.EXPENSE)
                .toList();
    }

    private List<SubscriptionDetector.Candidate> candidates(UUID userId, Map<UUID, Envelope> owned) {
        LocalDate today = today();
        LocalDate from = today.withDayOfMonth(1).minusMonths(SubscriptionDetector.WINDOW_MONTHS - 1);
        List<SubscriptionDetector.Charge> charges = ledger.findActiveExpensesByAuthorBetween(userId, from, today)
                .stream()
                .filter(entry -> owned.containsKey(entry.envelopeId()) && !owned.get(entry.envelopeId()).isTravel())
                .map(entry -> new SubscriptionDetector.Charge(entry.envelopeId(), entry.description(),
                        entry.amount(), entry.occurredAt()))
                .toList();
        Set<Dismissal> hidden = new HashSet<>(jdbc.query("""
                SELECT d.envelope_id, d.description_key FROM subscription_suggestion_dismissal d
                JOIN envelope e ON e.id = d.envelope_id WHERE e.owner_id = ?
                """, (rs, row) -> new Dismissal(rs.getObject(1, UUID.class), rs.getString(2)), userId));
        entries.findByEnvelopeIdIn(owned.keySet()).stream()
                .filter(entry -> !entry.isDeleted())
                .forEach(entry -> hidden.add(new Dismissal(entry.envelopeId(),
                        SubscriptionDetector.descriptionKey(entry.description()))));
        return SubscriptionDetector.detect(charges, today).stream()
                .filter(c -> !hidden.contains(
                        new Dismissal(c.envelopeId(), SubscriptionDetector.descriptionKey(c.description()))))
                .toList();
    }

    private static LocalDate nextDueDate(RecurringEntry entry, LocalDate today) {
        if (!entry.active()) return null;
        YearMonth month = entry.schedule().firstCompetence(today);
        if (month.isBefore(entry.firstCompetence())) month = entry.firstCompetence();
        return entry.schedule().dueDate(month);
    }

    private static PriceIncrease priceIncrease(LatestAmount latest) {
        if (latest == null || !latest.increased()) return null;
        return new PriceIncrease(Money.brl(latest.getPreviousAmount()), Money.brl(latest.getAmount()));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(LedgerService.BUSINESS_ZONE));
    }
}
