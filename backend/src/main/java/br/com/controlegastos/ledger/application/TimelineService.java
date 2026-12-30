package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.income.application.IncomeQuery.ExtraIncomeSnapshot;
import br.com.controlegastos.ledger.application.LedgerService.CurrencyTotal;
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
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Feed somente leitura de gastos, rendas extras e eventos de sistema, paginado por cursor (keyset em cada fonte, merge em memória). */
@Service
public class TimelineService {

    public enum TimelineType { EXPENSE, INCOME, MONTH_CLOSING, RECURRING_CONFIRMED, EXPENSE_EDITED, EXPENSE_DELETED }

    public record TimelineEvent(UUID id, TimelineType type, LocalDate occurredAt, Instant createdAt, Money amount,
                                String description, UUID envelopeId, UUID authorId, UUID entryId, String summary,
                                EnvelopeCurrency currency) {
        /** Evento em BRL. */
        TimelineEvent(UUID id, TimelineType type, LocalDate occurredAt, Instant createdAt, Money amount,
                      String description, UUID envelopeId, UUID authorId, UUID entryId, String summary) {
            this(id, type, occurredAt, createdAt, amount, description, envelopeId, authorId, entryId, summary,
                    EnvelopeCurrency.BRL);
        }

        TimelineEvent in(EnvelopeCurrency other) {
            return new TimelineEvent(id, type, occurredAt, createdAt, amount, description, envelopeId, authorId,
                    entryId, summary, other);
        }
    }

    /** Totais do período inteiro; só eventos EXPENSE e INCOME somam. Outras moedas ficam em {@code foreignExpenses}. */
    public record TimelineTotals(Money income, Money expenses, Money balance, List<CurrencyTotal> foreignExpenses) {
        /** Período sem gastos em outra moeda. */
        TimelineTotals(Money income, Money expenses, Money balance) {
            this(income, expenses, balance, List.of());
        }
    }

    /** {@code totals} é nulo quando a chamada traz cursor. */
    public record TimelinePage(List<TimelineEvent> items, String nextCursor, TimelineTotals totals) { }

    /** Ordem do feed. O id vai como texto: UUID.compareTo tem sinal, o uuid do PostgreSQL não. */
    static final Comparator<TimelineEvent> COMPARATOR = Comparator
            .comparing(TimelineEvent::occurredAt, Comparator.reverseOrder())
            .thenComparing(TimelineEvent::createdAt, Comparator.reverseOrder())
            .thenComparing(e -> e.id().toString(), Comparator.reverseOrder());

    private static final int MAX_SIZE = 100;
    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    private final LedgerEntryRepository entries;
    private final IncomeQuery incomes;
    private final LedgerEntryRevisionRepository revisions;
    private final RecurringOccurrenceRepository occurrences;
    private final MonthClosingAckRepository acks;
    private final AuthenticationService authentication;

    TimelineService(LedgerEntryRepository entries, IncomeQuery incomes, LedgerEntryRevisionRepository revisions,
                    RecurringOccurrenceRepository occurrences, MonthClosingAckRepository acks,
                    AuthenticationService authentication) {
        this.entries = entries;
        this.incomes = incomes;
        this.revisions = revisions;
        this.occurrences = occurrences;
        this.acks = acks;
        this.authentication = authentication;
    }

    @Transactional(readOnly = true)
    public TimelinePage timeline(LocalDate from, LocalDate to, String types, String q, String author, String cursor, int size) {
        if (from == null || to == null || from.isAfter(to)) throw new IllegalArgumentException("Intervalo de datas inválido");
        if (size < 1 || size > MAX_SIZE) throw new IllegalArgumentException("size deve estar entre 1 e 100");
        Set<TimelineType> wanted = parseTypes(types);
        AuthorFilter authorFilter = parseAuthor(author);
        String pattern = LedgerService.searchPattern(q);
        TimelineEvent after = decode(cursor);
        UUID userId = authentication.currentUserId();
        LocalDate afterDate = after == null ? null : after.occurredAt();
        Instant afterCreatedAt = after == null ? null : after.createdAt();
        UUID afterId = after == null ? null : after.id();

        List<TimelineEvent> merged = new ArrayList<>();
        if (wanted.contains(TimelineType.EXPENSE)) {
            List<LedgerEntry> expenses = entries.findTimeline(userId, from, to,
                    new HistoryFilter(pattern, null, authorFilter), afterDate, afterCreatedAt, afterId, size + 1);
            Map<UUID, EnvelopeCurrency> currencies = entries.currenciesOf(
                    expenses.stream().map(LedgerEntry::envelopeId).collect(Collectors.toSet()));
            expenses.forEach(e -> merged.add(expense(e).in(currencies.getOrDefault(e.envelopeId(), EnvelopeCurrency.BRL))));
        }
        // Renda extra é autoria do titular: some com author=OTHERS.
        if (wanted.contains(TimelineType.INCOME) && authorFilter != AuthorFilter.OTHERS) {
            incomes.extraEntries(userId, from, to, pattern, afterDate, afterCreatedAt, afterId, size + 1)
                    .forEach(i -> merged.add(income(i)));
        }
        // Eventos de sistema são do titular: somem com author=OTHERS, como a renda extra.
        if (authorFilter != AuthorFilter.OTHERS) {
            TimelineWindow window = TimelineWindow.of(from, to, SAO_PAULO, pattern, afterDate, afterCreatedAt, afterId, size + 1);
            if (wanted.contains(TimelineType.EXPENSE_EDITED) || wanted.contains(TimelineType.EXPENSE_DELETED)) {
                List<RevisionEvent> changes = revisions.findTimeline(userId, window);
                Map<UUID, EnvelopeCurrency> currencies = entries.currenciesOf(
                        changes.stream().map(RevisionEvent::envelopeId).collect(Collectors.toSet()));
                changes.stream()
                        .map(r -> revision(r, currencies.getOrDefault(r.envelopeId(), EnvelopeCurrency.BRL)))
                        .filter(e -> wanted.contains(e.type())).forEach(merged::add);
            }
            if (wanted.contains(TimelineType.RECURRING_CONFIRMED)) {
                occurrences.findConfirmedTimeline(userId, window).forEach(o -> merged.add(recurring(o)));
            }
            if (wanted.contains(TimelineType.MONTH_CLOSING)) {
                acks.findTimeline(userId, window.from(), window.to(), window.filterText(), window.pattern()).stream()
                        .map(a -> closing(userId, a))
                        .filter(e -> after == null || COMPARATOR.compare(e, after) > 0).forEach(merged::add);
            }
        }
        merged.sort(COMPARATOR);
        boolean hasMore = merged.size() > size;
        List<TimelineEvent> items = List.copyOf(merged.subList(0, Math.min(size, merged.size())));
        TimelineTotals totals = after == null ? totals(userId, from, to, wanted, authorFilter, pattern) : null;
        return new TimelinePage(items, hasMore ? encode(items.get(items.size() - 1)) : null, totals);
    }

    private TimelineTotals totals(UUID userId, LocalDate from, LocalDate to, Set<TimelineType> wanted, AuthorFilter author, String pattern) {
        HistoryFilter filter = new HistoryFilter(pattern, null, author);
        boolean withExpenses = wanted.contains(TimelineType.EXPENSE);
        Money expenses = withExpenses ? Money.brl(entries.sumHistory(userId, from, to, filter)) : Money.zero();
        List<CurrencyTotal> foreign = withExpenses
                ? LedgerService.currencyTotals(entries.sumForeignHistory(userId, from, to, filter)) : List.of();
        Money income = wanted.contains(TimelineType.INCOME) && author != AuthorFilter.OTHERS
                ? incomes.extraTotal(userId, from, to, pattern) : Money.zero();
        return new TimelineTotals(income, expenses, income.subtract(expenses), foreign);
    }

    static TimelineEvent expense(LedgerEntry e) {
        return new TimelineEvent(e.id(), TimelineType.EXPENSE, e.occurredAt(), e.createdAt(), e.amount(),
                e.description(), e.envelopeId(), e.authorId(), null, null);
    }

    static TimelineEvent income(ExtraIncomeSnapshot i) {
        return new TimelineEvent(i.id(), TimelineType.INCOME, i.occurredOn(), i.createdAt(), i.amount(),
                i.description(), null, null, null, null);
    }

    private static LocalDate dayOf(Instant instant) {
        return instant.atZone(SAO_PAULO).toLocalDate();
    }

    private static TimelineEvent revision(RevisionEvent r, EnvelopeCurrency currency) {
        boolean deleted = r.action().equals("DELETE");
        return new TimelineEvent(r.id(), deleted ? TimelineType.EXPENSE_DELETED : TimelineType.EXPENSE_EDITED,
                dayOf(r.changedAt()), r.changedAt(), Money.brl(r.amount()), r.description(), null, null, r.entryId(),
                deleted ? null : editSummary(r, currency), currency);
    }

    private static String editSummary(RevisionEvent r, EnvelopeCurrency currency) {
        List<String> parts = new ArrayList<>();
        if (r.previousAmount().compareTo(r.amount()) != 0) {
            parts.add("Valor: " + formatted(r.previousAmount(), currency) + " → " + formatted(r.amount(), currency));
        }
        if (!Objects.equals(r.previousDescription(), r.description())) {
            parts.add("Descrição: " + text(r.previousDescription()) + " → " + text(r.description()));
        }
        if (!r.previousEnvelopeId().equals(r.envelopeId())) parts.add("Verba alterada");
        return parts.isEmpty() ? "Sem alterações" : String.join("; ", parts);
    }

    private static String formatted(BigDecimal amount, EnvelopeCurrency currency) {
        return String.format(PT_BR, "%s %,.2f", currency.symbol(), amount);
    }

    private static String text(String description) {
        return description == null || description.isBlank() ? "(sem descrição)" : description;
    }

    private static TimelineEvent recurring(ConfirmedEvent o) {
        return new TimelineEvent(o.id(), TimelineType.RECURRING_CONFIRMED, dayOf(o.resolvedAt()), o.resolvedAt(),
                Money.brl(o.amount()), o.description(), null, null, o.entryId(), null);
    }

    /** Sem UUID próprio na tabela: id estável derivado de (titular, mês). */
    private static TimelineEvent closing(UUID ownerId, MonthClosingAck a) {
        UUID id = UUID.nameUUIDFromBytes(("month-closing|" + ownerId + "|" + a.month()).getBytes(StandardCharsets.UTF_8));
        return new TimelineEvent(id, TimelineType.MONTH_CLOSING, dayOf(a.seenAt()), a.seenAt(), null, a.month(), null, null,
                null, null);
    }

    private static Set<TimelineType> parseTypes(String types) {
        if (types == null || types.isBlank()) return EnumSet.allOf(TimelineType.class);
        Set<TimelineType> result = EnumSet.noneOf(TimelineType.class);
        for (String part : types.split(",")) {
            try {
                result.add(TimelineType.valueOf(part.strip()));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("types deve conter " + Arrays.toString(TimelineType.values()));
            }
        }
        return result;
    }

    private static AuthorFilter parseAuthor(String author) {
        if (author == null || author.isBlank()) return AuthorFilter.ANY;
        String value = author.strip();
        if (!value.equals("ME") && !value.equals("OTHERS")) throw new IllegalArgumentException("author deve ser ME ou OTHERS");
        return AuthorFilter.valueOf(value);
    }

    /** Cursor opaco só carrega posição; a autorização é reaplicada em cada consulta. */
    private static String encode(TimelineEvent last) {
        String raw = last.occurredAt() + "|" + last.createdAt() + "|" + last.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static TimelineEvent decode(String cursor) {
        if (cursor == null || cursor.isBlank()) return null;
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", -1);
            if (parts.length != 3) throw new IllegalArgumentException();
            return new TimelineEvent(UUID.fromString(parts[2]), null, LocalDate.parse(parts[0]), Instant.parse(parts[1]),
                    null, null, null, null, null, null);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("cursor inválido");
        }
    }
}
