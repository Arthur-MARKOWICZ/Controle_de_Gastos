package br.com.controlegastos.ledger.infrastructure;

import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.ledger.domain.LedgerEntry;
import br.com.controlegastos.ledger.domain.LedgerKind;
import java.time.LocalDate;
import java.util.Set;
import java.util.List;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    @Query(value = "SELECT COALESCE(SUM(amount), 0) FROM ledger_entry WHERE envelope_id = :envelopeId AND kind = CAST(:kind AS VARCHAR) AND occurred_at <= :until AND deleted_at IS NULL", nativeQuery = true)
    java.math.BigDecimal sumAmountUpTo(@Param("envelopeId") UUID envelopeId, @Param("kind") String kind, @Param("until") LocalDate until);

    default java.math.BigDecimal sumAmountUpTo(UUID envelopeId, LedgerKind kind, LocalDate until) {
        return sumAmountUpTo(envelopeId, kind.name(), until);
    }

    @Query(value = """
        SELECT COALESCE(SUM(amount), 0) FROM ledger_entry
        WHERE envelope_id = :envelopeId AND kind = CAST(:kind AS VARCHAR)
          AND occurred_at >= :from AND occurred_at <= :until AND deleted_at IS NULL
        """, nativeQuery = true)
    java.math.BigDecimal sumAmountBetween(
            @Param("envelopeId") UUID envelopeId,
            @Param("kind") String kind,
            @Param("from") LocalDate from,
            @Param("until") LocalDate until);

    default java.math.BigDecimal sumAmountBetween(UUID envelopeId, LedgerKind kind, LocalDate from, LocalDate until) {
        return sumAmountBetween(envelopeId, kind.name(), from, until);
    }

    Page<LedgerEntry> findByEnvelopeIdOrderByOccurredAtDescCreatedAtDesc(UUID envelopeId, Pageable pageable);

    Page<LedgerEntry> findByEnvelopeIdAndKindOrderByOccurredAtDescCreatedAtDesc(UUID envelopeId, LedgerKind kind, Pageable pageable);

    @Query("""
        SELECT e FROM LedgerEntry e WHERE e.envelopeId = :envelopeId
          AND e.deletedAt IS NULL
          AND (:filterKind = false OR e.kind = :kind)
          AND (:filterMonth = false OR e.occurredAt >= :monthStart)
          AND (:filterMonth = false OR e.occurredAt <= :monthEnd)
          AND (:filterAuthor = false OR e.authorId = :authorId)
        ORDER BY e.occurredAt DESC, e.createdAt DESC
        """)
    Page<LedgerEntry> findFiltered(
            @Param("envelopeId") UUID envelopeId,
            @Param("filterKind") boolean filterKind,
            @Param("kind") LedgerKind kind,
            @Param("filterMonth") boolean filterMonth,
            @Param("monthStart") LocalDate monthStart,
            @Param("monthEnd") LocalDate monthEnd,
            @Param("filterAuthor") boolean filterAuthor,
            @Param("authorId") UUID authorId,
            Pageable pageable);

    default Page<LedgerEntry> findFiltered(
            UUID envelopeId,
            LedgerKind kind,
            LocalDate monthStart,
            LocalDate monthEnd,
            Pageable pageable) {
        return findFiltered(envelopeId, kind, monthStart, monthEnd, null, pageable);
    }

    /** {@code onlyAuthorId} não nulo restringe aos lançamentos desse autor (perfil dependente). */
    default Page<LedgerEntry> findFiltered(
            UUID envelopeId,
            LedgerKind kind,
            LocalDate monthStart,
            LocalDate monthEnd,
            UUID onlyAuthorId,
            Pageable pageable) {
        boolean filterKind = kind != null;
        boolean filterMonth = monthStart != null && monthEnd != null;
        return findFiltered(
                envelopeId,
                filterKind,
                filterKind ? kind : LedgerKind.EXPENSE,
                filterMonth,
                filterMonth ? monthStart : LocalDate.EPOCH,
                filterMonth ? monthEnd : LocalDate.EPOCH,
                onlyAuthorId != null,
                onlyAuthorId != null ? onlyAuthorId : new UUID(0, 0),
                pageable);
    }

    /** Modo do filtro de autor do histórico: todos, só a pessoa autenticada ou só outras pessoas. */
    enum AuthorFilter { ANY, ME, OTHERS }

    /**
     * Filtros opcionais do histórico, já normalizados: {@code textPattern} é o padrão
     * {@code LIKE} em minúsculas com curingas escapados; nulos desligam o filtro.
     */
    record HistoryFilter(String textPattern, UUID envelopeId, AuthorFilter author) {
        public static final HistoryFilter NONE = new HistoryFilter(null, null, AuthorFilter.ANY);
    }

    @Query("""
        SELECT e FROM LedgerEntry e
        WHERE e.kind = br.com.controlegastos.ledger.domain.LedgerKind.EXPENSE
          AND e.occurredAt BETWEEN :from AND :to
          AND (
            e.ownerId = :userId OR EXISTS (
              SELECT 1 FROM EnvelopeParticipant participant
              WHERE participant.envelopeId = e.envelopeId AND participant.userId = :userId
                AND (participant.profile <> br.com.controlegastos.envelopes.domain.ParticipantProfile.DEPENDENT
                     OR e.authorId = :userId)
            )
          )
          AND (
            e.deletedAt IS NULL OR (:includeDeleted = true AND e.ownerId = :userId)
          )
          AND (:filterText = false OR LOWER(e.description) LIKE :pattern ESCAPE '\\')
          AND (:filterEnvelope = false OR e.envelopeId = :envelopeId)
          AND (:author = 'ANY' OR (:author = 'ME' AND e.authorId = :userId) OR (:author = 'OTHERS' AND e.authorId <> :userId))
        ORDER BY e.occurredAt DESC, e.createdAt DESC
        """)
    Page<LedgerEntry> findHistory(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("includeDeleted") boolean includeDeleted,
            @Param("filterText") boolean filterText,
            @Param("pattern") String pattern,
            @Param("filterEnvelope") boolean filterEnvelope,
            @Param("envelopeId") UUID envelopeId,
            @Param("author") String author,
            Pageable pageable);

    default Page<LedgerEntry> findHistory(
            UUID userId, LocalDate from, LocalDate to, boolean includeDeleted, HistoryFilter filter, Pageable pageable) {
        return findHistory(userId, from, to, includeDeleted,
                filter.textPattern() != null, filter.textPattern() != null ? filter.textPattern() : "",
                filter.envelopeId() != null, filter.envelopeId() != null ? filter.envelopeId() : userId,
                filter.author().name(), pageable);
    }

    @Query("""
        SELECT e FROM LedgerEntry e
        WHERE e.kind = br.com.controlegastos.ledger.domain.LedgerKind.EXPENSE
          AND e.occurredAt BETWEEN :from AND :to
          AND e.deletedAt IS NULL
          AND (
            e.ownerId = :userId OR EXISTS (
              SELECT 1 FROM EnvelopeParticipant participant
              WHERE participant.envelopeId = e.envelopeId AND participant.userId = :userId
                AND (participant.profile <> br.com.controlegastos.envelopes.domain.ParticipantProfile.DEPENDENT
                     OR e.authorId = :userId)
            )
          )
          AND (:filterText = false OR LOWER(e.description) LIKE :pattern ESCAPE '\\')
          AND (:author = 'ANY' OR (:author = 'ME' AND e.authorId = :userId) OR (:author = 'OTHERS' AND e.authorId <> :userId))
          AND (:hasAfter = false OR e.occurredAt < :afterDate
            OR (e.occurredAt = :afterDate AND (e.createdAt < :afterCreatedAt
              OR (e.createdAt = :afterCreatedAt AND e.id < :afterId))))
        ORDER BY e.occurredAt DESC, e.createdAt DESC, e.id DESC
        """)
    java.util.List<LedgerEntry> findTimeline(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("filterText") boolean filterText,
            @Param("pattern") String pattern,
            @Param("author") String author,
            @Param("hasAfter") boolean hasAfter,
            @Param("afterDate") LocalDate afterDate,
            @Param("afterCreatedAt") java.time.Instant afterCreatedAt,
            @Param("afterId") UUID afterId,
            Pageable limit);

    /** Feed por keyset: gastos visíveis estritamente após a posição (nula = início), na ordem do feed. */
    default java.util.List<LedgerEntry> findTimeline(UUID userId, LocalDate from, LocalDate to, HistoryFilter filter,
            LocalDate afterDate, java.time.Instant afterCreatedAt, UUID afterId, int limit) {
        boolean hasAfter = afterDate != null;
        return findTimeline(userId, from, to, filter.textPattern() != null,
                filter.textPattern() != null ? filter.textPattern() : "", filter.author().name(), hasAfter,
                hasAfter ? afterDate : LocalDate.EPOCH, hasAfter ? afterCreatedAt : java.time.Instant.EPOCH,
                hasAfter ? afterId : new UUID(0, 0), org.springframework.data.domain.PageRequest.of(0, limit));
    }

    /** Gastos ativos do histórico com os mesmos filtros de {@link #findHistory}, junto da moeda da verba. */
    String HISTORY_EXPENSES = """
        FROM ledger_entry e JOIN envelope v ON v.id = e.envelope_id
        WHERE e.kind = 'EXPENSE'
          AND e.occurred_at BETWEEN :from AND :to
          AND e.deleted_at IS NULL
          AND (
            e.owner_id = :userId OR EXISTS (
              SELECT 1 FROM envelope_participant participant
              WHERE participant.envelope_id = e.envelope_id AND participant.user_id = :userId
                AND (participant.profile <> 'DEPENDENT' OR e.author_id = :userId)
            )
          )
          AND (:filterText = false OR lower(e.description) LIKE :pattern ESCAPE '\\')
          AND (:filterEnvelope = false OR e.envelope_id = :envelopeId)
          AND (CAST(:author AS VARCHAR) = 'ANY'
               OR (CAST(:author AS VARCHAR) = 'ME' AND e.author_id = :userId)
               OR (CAST(:author AS VARCHAR) = 'OTHERS' AND e.author_id <> :userId))
        """;

    /** Só verbas em BRL; as outras moedas saem em {@link #sumForeignHistory} (ADR-0056). */
    @Query(value = "SELECT COALESCE(SUM(e.amount), 0) " + HISTORY_EXPENSES + " AND v.currency = 'BRL'",
            nativeQuery = true)
    java.math.BigDecimal sumHistory(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("filterText") boolean filterText,
            @Param("pattern") String pattern,
            @Param("filterEnvelope") boolean filterEnvelope,
            @Param("envelopeId") UUID envelopeId,
            @Param("author") String author);

    default java.math.BigDecimal sumHistory(UUID userId, LocalDate from, LocalDate to, HistoryFilter filter) {
        return sumHistory(userId, from, to,
                filter.textPattern() != null, filter.textPattern() != null ? filter.textPattern() : "",
                filter.envelopeId() != null, filter.envelopeId() != null ? filter.envelopeId() : userId,
                filter.author().name());
    }

    @Query(value = "SELECT v.currency, SUM(e.amount) " + HISTORY_EXPENSES
            + " AND v.currency <> 'BRL' GROUP BY v.currency ORDER BY v.currency", nativeQuery = true)
    List<Object[]> sumForeignHistory(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("filterText") boolean filterText,
            @Param("pattern") String pattern,
            @Param("filterEnvelope") boolean filterEnvelope,
            @Param("envelopeId") UUID envelopeId,
            @Param("author") String author);

    default List<Object[]> sumForeignHistory(UUID userId, LocalDate from, LocalDate to, HistoryFilter filter) {
        return sumForeignHistory(userId, from, to,
                filter.textPattern() != null, filter.textPattern() != null ? filter.textPattern() : "",
                filter.envelopeId() != null, filter.envelopeId() != null ? filter.envelopeId() : userId,
                filter.author().name());
    }

    /** Moeda de cada verba informada; o gasto está sempre na moeda da verba dele. */
    @Query("SELECT v.id, v.currency FROM Envelope v WHERE v.id IN :ids")
    List<Object[]> findCurrencies(@Param("ids") Collection<UUID> ids);

    default java.util.Map<UUID, EnvelopeCurrency> currenciesOf(Collection<UUID> envelopeIds) {
        return findCurrencies(envelopeIds).stream().collect(java.util.stream.Collectors.toMap(
                row -> (UUID) row[0], row -> (EnvelopeCurrency) row[1]));
    }

    @Query(value = """
        SELECT COALESCE(SUM(amount), 0) FROM ledger_entry
        WHERE envelope_id = :envelopeId AND kind = 'EXPENSE' AND deleted_at IS NULL
        """, nativeQuery = true)
    java.math.BigDecimal sumExpenses(@Param("envelopeId") UUID envelopeId);

    /** Conta também lançamento excluído e o que foi movido para outra verba. */
    @Query(value = """
        SELECT EXISTS (SELECT 1 FROM ledger_entry WHERE envelope_id = :envelopeId)
            OR EXISTS (SELECT 1 FROM ledger_entry_revision WHERE previous_envelope_id = :envelopeId)
        """, nativeQuery = true)
    boolean hadEntries(@Param("envelopeId") UUID envelopeId);

    @Query("""
        SELECT e FROM LedgerEntry e
        WHERE e.kind = br.com.controlegastos.ledger.domain.LedgerKind.EXPENSE
          AND e.occurredAt BETWEEN :from AND :to
          AND e.deletedAt IS NULL
          AND (
            e.ownerId = :userId OR EXISTS (
              SELECT 1 FROM EnvelopeParticipant participant
              WHERE participant.envelopeId = e.envelopeId AND participant.userId = :userId
                AND (participant.profile <> br.com.controlegastos.envelopes.domain.ParticipantProfile.DEPENDENT
                     OR e.authorId = :userId)
            )
          )
        ORDER BY e.occurredAt ASC, e.createdAt ASC
        """)
    java.util.List<LedgerEntry> findActiveHistory(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** Alimenta os relatórios em reais: só verbas em BRL (ADR-0056). */
    @Query("""
        SELECT e FROM LedgerEntry e
        WHERE e.occurredAt BETWEEN :from AND :to
          AND e.deletedAt IS NULL
          AND EXISTS (SELECT 1 FROM Envelope v WHERE v.id = e.envelopeId
            AND v.currency = br.com.controlegastos.envelopes.domain.EnvelopeCurrency.BRL)
          AND (
            e.ownerId = :userId OR EXISTS (
              SELECT 1 FROM EnvelopeParticipant participant
              WHERE participant.envelopeId = e.envelopeId AND participant.userId = :userId
                AND (participant.profile <> br.com.controlegastos.envelopes.domain.ParticipantProfile.DEPENDENT
                     OR e.authorId = :userId)
            )
          )
        ORDER BY e.occurredAt ASC, e.createdAt ASC
        """)
    java.util.List<LedgerEntry> findActiveVisibleEntries(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    boolean existsByAuthorIdAndKindAndOccurredAtAndDeletedAtIsNull(
            UUID authorId, br.com.controlegastos.ledger.domain.LedgerKind kind, java.time.LocalDate occurredAt);

    @Query("""
        SELECT e FROM LedgerEntry e
        WHERE e.kind = br.com.controlegastos.ledger.domain.LedgerKind.EXPENSE
          AND e.authorId = :authorId
          AND e.deletedAt IS NULL
          AND e.occurredAt BETWEEN :from AND :to
        ORDER BY e.createdAt DESC
        """)
    java.util.List<LedgerEntry> findActiveExpensesByAuthorBetween(
            @Param("authorId") UUID authorId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** Gastos ativos do período por autor (acerto de contas); sem exclusões nem pendentes. */
    @Query(value = """
        SELECT e.author_id, SUM(e.amount) FROM ledger_entry e
        WHERE e.envelope_id = :envelopeId AND e.kind = 'EXPENSE' AND e.deleted_at IS NULL
          AND e.occurred_at BETWEEN :from AND :to
        GROUP BY e.author_id
        """, nativeQuery = true)
    java.util.List<Object[]> sumExpensesByAuthor(
            @Param("envelopeId") UUID envelopeId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Gastos ativos de um autor no período, fora os ids informados (mesada ignora gastos já aprovados). */
    @Query(value = """
        SELECT COALESCE(SUM(e.amount), 0) FROM ledger_entry e
        WHERE e.envelope_id = :envelopeId AND e.author_id = :authorId AND e.kind = 'EXPENSE'
          AND e.deleted_at IS NULL AND e.occurred_at BETWEEN :from AND :to
          AND e.id NOT IN (:excluded)
        """, nativeQuery = true)
    java.math.BigDecimal sumExpensesByAuthorExcluding(
            @Param("envelopeId") UUID envelopeId, @Param("authorId") UUID authorId,
            @Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("excluded") java.util.Collection<UUID> excluded);

    List<LedgerEntry> findByAuthorIdAndKindAndDeletedAtIsNullAndOccurredAtGreaterThanEqual(
            UUID authorId, LedgerKind kind, LocalDate since);

    @Query("SELECT e.importFingerprint FROM LedgerEntry e WHERE e.authorId = :authorId AND e.importFingerprint IN :fingerprints")
    Set<String> findImportedFingerprints(@Param("authorId") UUID authorId,
                                         @Param("fingerprints") Collection<String> fingerprints);
}
