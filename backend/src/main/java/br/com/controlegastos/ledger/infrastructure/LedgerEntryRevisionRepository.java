package br.com.controlegastos.ledger.infrastructure;

import br.com.controlegastos.ledger.domain.LedgerEntryRevision;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRevisionRepository extends JpaRepository<LedgerEntryRevision, UUID> {
    Slice<LedgerEntryRevision> findByLedgerEntryIdOrderByChangedAtDescIdDesc(UUID ledgerEntryId, Pageable pageable);

    /**
     * Revisões do titular no período, mais recentes primeiro, com o "depois" derivado da revisão seguinte do mesmo
     * gasto ou, se não houver, do estado atual. A janela vê todas as revisões do dono; período, texto e cursor
     * ficam na consulta externa. Em {@code DELETE}, valor e descrição são os de antes da exclusão.
     */
    @Query(value = """
        WITH r AS (
            SELECT v.id, v.ledger_entry_id, v.action, v.changed_at, v.previous_amount, v.previous_description,
                   v.previous_envelope_id,
                   LEAD(v.id) OVER w AS next_id, LEAD(v.previous_amount) OVER w AS next_amount,
                   LEAD(v.previous_description) OVER w AS next_description,
                   LEAD(v.previous_envelope_id) OVER w AS next_envelope_id
            FROM ledger_entry_revision v
            WHERE v.owner_id = :ownerId
            WINDOW w AS (PARTITION BY v.ledger_entry_id ORDER BY v.changed_at, v.id)
        ), t AS (
            SELECT r.id, r.ledger_entry_id AS entry_id, r.action, r.changed_at, r.previous_amount,
                   r.previous_description, r.previous_envelope_id,
                   CASE WHEN r.action = 'DELETE' THEN r.previous_amount
                        WHEN r.next_id IS NULL THEN e.amount ELSE r.next_amount END AS amount,
                   CASE WHEN r.action = 'DELETE' THEN r.previous_description
                        WHEN r.next_id IS NULL THEN e.description ELSE r.next_description END AS description,
                   CASE WHEN r.next_id IS NULL THEN e.envelope_id ELSE r.next_envelope_id END AS envelope_id
            FROM r JOIN ledger_entry e ON e.id = r.ledger_entry_id
        )
        SELECT t.id AS id, t.entry_id AS entryId, t.action AS action, t.changed_at AS changedAt, t.amount AS amount,
               t.description AS description, t.previous_amount AS previousAmount,
               t.previous_description AS previousDescription, t.previous_envelope_id AS previousEnvelopeId,
               t.envelope_id AS envelopeId
        FROM t
        WHERE t.changed_at >= :#{#w.from()} AND t.changed_at < :#{#w.to()}
          AND (:#{#w.filterText()} = false OR LOWER(t.description) LIKE :#{#w.pattern()} ESCAPE '\\')
          AND (:#{#w.hasAfter()} = false OR t.changed_at < :#{#w.dayStart()}
            OR (t.changed_at < :#{#w.dayEnd()} AND (t.changed_at < :#{#w.afterCreatedAt()}
              OR (t.changed_at = :#{#w.afterCreatedAt()} AND t.id < :#{#w.afterId()}))))
        ORDER BY t.changed_at DESC, t.id DESC
        LIMIT :#{#w.limit()}
        """, nativeQuery = true)
    List<RevisionRow> findTimelineRows(@Param("ownerId") UUID ownerId, @Param("w") TimelineWindow window);

    default List<RevisionEvent> findTimeline(UUID ownerId, TimelineWindow window) {
        return findTimelineRows(ownerId, window).stream()
                .map(r -> new RevisionEvent(r.getId(), r.getEntryId(), r.getAction(), r.getChangedAt(), r.getAmount(),
                        r.getDescription(), r.getPreviousAmount(), r.getPreviousDescription(),
                        r.getPreviousEnvelopeId(), r.getEnvelopeId()))
                .toList();
    }

    interface RevisionRow {
        UUID getId();
        UUID getEntryId();
        String getAction();
        Instant getChangedAt();
        BigDecimal getAmount();
        String getDescription();
        BigDecimal getPreviousAmount();
        String getPreviousDescription();
        UUID getPreviousEnvelopeId();
        UUID getEnvelopeId();
    }

    /** {@code amount}/{@code description}/{@code envelopeId} são o estado depois (em {@code DELETE}, o de antes). */
    record RevisionEvent(UUID id, UUID entryId, String action, Instant changedAt, BigDecimal amount, String description,
                         BigDecimal previousAmount, String previousDescription, UUID previousEnvelopeId, UUID envelopeId) { }
}
