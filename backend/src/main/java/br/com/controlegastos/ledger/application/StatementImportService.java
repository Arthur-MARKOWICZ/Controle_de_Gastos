package br.com.controlegastos.ledger.application;

import br.com.controlegastos.envelopes.application.CurrencyMismatchException;
import br.com.controlegastos.envelopes.application.EnvelopeForbiddenException;
import br.com.controlegastos.envelopes.application.EnvelopeService;
import br.com.controlegastos.envelopes.domain.Envelope;
import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.domain.LedgerKind;
import br.com.controlegastos.ledger.infrastructure.LedgerEntryRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Importação de extrato e fatura (ADR-0044). O arquivo só existe em memória e nada dele vai para log. */
@Service
public class StatementImportService {

    public static final long MAX_FILE_BYTES = 512 * 1024;

    private final LedgerService ledger;
    private final LedgerEntryRepository entries;
    private final EnvelopeService envelopes;
    private final AuthenticationService authentication;
    private final Clock clock;

    StatementImportService(LedgerService ledger, LedgerEntryRepository entries, EnvelopeService envelopes,
                           AuthenticationService authentication, Clock clock) {
        this.ledger = ledger;
        this.entries = entries;
        this.envelopes = envelopes;
        this.authentication = authentication;
        this.clock = clock;
    }

    // Sem transação: a única escrita é a criação sob demanda de "Sem categoria".
    public List<PreviewLine> preview(byte[] content, StatementSource source) {
        if (content.length > MAX_FILE_BYTES) throw new MaxUploadSizeExceededException(MAX_FILE_BYTES);
        LocalDate today = today();
        List<StatementLine> lines = StatementParser.parse(content, source, today);
        UUID userId = authentication.currentUserId();
        UUID uncategorized = envelopes.getOrCreateUncategorized().id();

        LocalDate yearAgo = today.minusDays(365);
        LocalDate since = lines.stream().map(StatementLine::occurredAt).filter(Objects::nonNull)
                .filter(date -> date.isBefore(yearAgo)).min(Comparator.naturalOrder()).orElse(yearAgo);
        List<LedgerEntry> history = entries.findByAuthorIdAndKindAndDeletedAtIsNullAndOccurredAtGreaterThanEqual(
                userId, LedgerKind.EXPENSE, since);
        Map<String, UUID> suggestions = suggestions(userId, history, yearAgo);
        // O extrato é em BRL: gasto de mesmo número em outra moeda não é duplicata (ADR-0056).
        Map<UUID, EnvelopeCurrency> currencies = entries.currenciesOf(
                history.stream().map(LedgerEntry::envelopeId).collect(Collectors.toSet()));
        Set<String> manual = history.stream().filter(entry -> entry.importFingerprint() == null)
                .filter(entry -> currencies.get(entry.envelopeId()) == EnvelopeCurrency.BRL)
                .map(entry -> dayAndAmount(entry.occurredAt(), entry.amount())).collect(Collectors.toSet());
        Set<String> imported = imported(userId, lines.stream().map(StatementLine::fingerprint).toList());

        return lines.stream().map(line -> {
            Status status = line.rejectionReason() != null ? Status.REJECTED
                    : line.ignored() ? Status.IGNORED
                    : imported.contains(line.fingerprint()) ? Status.ALREADY_IMPORTED
                    : manual.contains(dayAndAmount(line.occurredAt(), line.amount())) ? Status.POSSIBLE_DUPLICATE
                    : Status.NEW;
            UUID envelopeId = suggestions.getOrDefault(
                    StatementParser.normalizeDescription(line.description()), uncategorized);
            return new PreviewLine(line, envelopeId, status);
        }).toList();
    }

    /** Atômica: qualquer linha inválida desfaz o lote inteiro. Linhas já importadas são puladas. */
    @Transactional
    public ImportResult confirm(List<ConfirmLine> lines) {
        if (lines == null || lines.size() > StatementParser.MAX_TRANSACTIONS) {
            throw new IllegalArgumentException("Informe até 1.000 linhas");
        }
        UUID userId = authentication.currentUserId();
        LocalDate tomorrow = today().plusDays(1);
        for (ConfirmLine line : lines) {
            if (line == null || line.fingerprint() == null || !line.fingerprint().matches("[0-9a-f]{64}")
                    || line.occurredAt() == null || line.occurredAt().isAfter(tomorrow)
                    || line.amount() == null || !line.amount().matches("\\d{1,17}\\.\\d{2}")
                    || line.envelopeId() == null) {
                throw new IllegalArgumentException("Linha inválida");
            }
        }
        UUID[] envelopeIds = lines.stream().map(ConfirmLine::envelopeId).distinct().toArray(UUID[]::new);
        if (envelopeIds.length > 0) envelopes.lockTravel(envelopeIds);
        Map<UUID, Envelope> owned = new HashMap<>();
        for (UUID id : envelopeIds) owned.put(id, requireOwn(id, userId));

        Set<String> seen = imported(userId, lines.stream().map(ConfirmLine::fingerprint).toList());
        int created = 0;
        for (ConfirmLine line : lines) {
            if (!seen.add(line.fingerprint())) continue;
            ledger.registerImported(owned.get(line.envelopeId()), Money.brl(line.amount()), line.occurredAt(),
                    truncate(line.description()), line.fingerprint());
            created++;
        }
        return new ImportResult(created, lines.size() - created);
    }

    /** Terceiro recebe "não encontrada"; participante, "proibido". */
    private Envelope requireOwn(UUID envelopeId, UUID userId) {
        Envelope envelope = envelopes.getVisible(envelopeId);
        if (!envelope.ownerId().equals(userId)) {
            throw new EnvelopeForbiddenException("A importação aceita apenas verbas próprias");
        }
        if (!envelope.countsInBrlTotals()) throw new CurrencyMismatchException();
        return envelope;
    }

    /** Por descrição normalizada: a verba própria ativa mais usada nos últimos 365 dias; empate, a mais recente. */
    private Map<String, UUID> suggestions(UUID userId, List<LedgerEntry> history, LocalDate since) {
        Set<UUID> own = envelopes.listVisible().stream()
                .filter(envelope -> envelope.ownerId().equals(userId) && !envelope.isArchived()
                        && envelope.countsInBrlTotals())
                .map(Envelope::id).collect(Collectors.toSet());
        Comparator<Usage> ranking = Comparator.comparingInt(Usage::count)
                .thenComparing(Usage::lastUsed).thenComparing(Usage::lastCreated);
        Map<String, Map<UUID, Usage>> byDescription = new HashMap<>();
        for (LedgerEntry entry : history) {
            String key = StatementParser.normalizeDescription(entry.description());
            if (key.isEmpty() || entry.occurredAt().isBefore(since) || !own.contains(entry.envelopeId())) continue;
            byDescription.computeIfAbsent(key, ignored -> new HashMap<>()).merge(entry.envelopeId(),
                    new Usage(entry.envelopeId(), 1, entry.occurredAt(), entry.createdAt()), Usage::plus);
        }
        return byDescription.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                e -> e.getValue().values().stream().max(ranking).orElseThrow().envelopeId()));
    }

    /** Inclui gastos excluídos e movidos: a chave é o autor, que não muda (ADR-0044). */
    private Set<String> imported(UUID userId, List<String> fingerprints) {
        return entries.findImportedFingerprints(userId, fingerprints);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(LedgerService.BUSINESS_ZONE));
    }

    private static String dayAndAmount(LocalDate date, Money amount) {
        return date + "|" + amount.toPlainString();
    }

    private static String truncate(String description) {
        if (description == null) return null;
        String clean = StatementParser.clean(description);
        if (clean.length() <= 140) return clean;
        // Não corta um caractere suplementar ao meio.
        return clean.substring(0, Character.isHighSurrogate(clean.charAt(139)) ? 139 : 140);
    }

    public enum Status { NEW, ALREADY_IMPORTED, POSSIBLE_DUPLICATE, IGNORED, REJECTED }

    public record PreviewLine(StatementLine line, UUID envelopeId, Status status) { }

    public record ConfirmLine(String fingerprint, LocalDate occurredAt, String amount, String description,
                              UUID envelopeId) { }

    public record ImportResult(int created, int skipped) { }

    private record Usage(UUID envelopeId, int count, LocalDate lastUsed, java.time.Instant lastCreated) {
        Usage plus(Usage other) {
            return new Usage(envelopeId, count + other.count,
                    lastUsed.isAfter(other.lastUsed) ? lastUsed : other.lastUsed,
                    lastCreated.isAfter(other.lastCreated) ? lastCreated : other.lastCreated);
        }
    }
}
