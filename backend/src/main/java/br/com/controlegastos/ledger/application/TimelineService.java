package br.com.controlegastos.ledger.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.income.application.IncomeQuery;
import br.com.controlegastos.income.application.IncomeQuery.ExtraIncomeSnapshot;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository.AuthorFilter;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository.HistoryFilter;
import br.com.controlegastos.shared.money.Money;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Feed somente leitura de gastos e rendas extras, paginado por cursor (keyset em cada fonte, merge em memória). */
@Service
public class TimelineService {

    public enum TimelineType { EXPENSE, INCOME }

    public record TimelineEvent(UUID id, TimelineType type, LocalDate occurredAt, Instant createdAt, Money amount,
                                String description, UUID envelopeId, UUID authorId) { }

    public record TimelinePage(List<TimelineEvent> items, String nextCursor) { }

    /** Ordem do feed. O id vai como texto: UUID.compareTo tem sinal, o uuid do PostgreSQL não. */
    static final Comparator<TimelineEvent> COMPARATOR = Comparator
            .comparing(TimelineEvent::occurredAt, Comparator.reverseOrder())
            .thenComparing(TimelineEvent::createdAt, Comparator.reverseOrder())
            .thenComparing(e -> e.id().toString(), Comparator.reverseOrder());

    private static final int MAX_SIZE = 100;

    private final LedgerEntryRepository entries;
    private final IncomeQuery incomes;
    private final AuthenticationService authentication;

    TimelineService(LedgerEntryRepository entries, IncomeQuery incomes, AuthenticationService authentication) {
        this.entries = entries;
        this.incomes = incomes;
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
            entries.findTimeline(userId, from, to, new HistoryFilter(pattern, null, authorFilter),
                    afterDate, afterCreatedAt, afterId, size + 1).forEach(e -> merged.add(expense(e)));
        }
        // Renda extra é autoria do titular: some com author=OTHERS.
        if (wanted.contains(TimelineType.INCOME) && authorFilter != AuthorFilter.OTHERS) {
            incomes.extraEntries(userId, from, to, pattern, afterDate, afterCreatedAt, afterId, size + 1)
                    .forEach(i -> merged.add(income(i)));
        }
        merged.sort(COMPARATOR);
        boolean hasMore = merged.size() > size;
        List<TimelineEvent> items = List.copyOf(merged.subList(0, Math.min(size, merged.size())));
        return new TimelinePage(items, hasMore ? encode(items.get(items.size() - 1)) : null);
    }

    static TimelineEvent expense(LedgerEntry e) {
        return new TimelineEvent(e.id(), TimelineType.EXPENSE, e.occurredAt(), e.createdAt(), e.amount(),
                e.description(), e.envelopeId(), e.authorId());
    }

    static TimelineEvent income(ExtraIncomeSnapshot i) {
        return new TimelineEvent(i.id(), TimelineType.INCOME, i.occurredOn(), i.createdAt(), i.amount(),
                i.description(), null, null);
    }

    private static Set<TimelineType> parseTypes(String types) {
        if (types == null || types.isBlank()) return EnumSet.allOf(TimelineType.class);
        Set<TimelineType> result = EnumSet.noneOf(TimelineType.class);
        for (String part : types.split(",")) {
            try {
                result.add(TimelineType.valueOf(part.strip()));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException("types deve conter EXPENSE e/ou INCOME");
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
                    null, null, null, null);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("cursor inválido");
        }
    }
}
