package br.com.controlegastos.income.infrastructure;

import br.com.controlegastos.income.domain.IncomeEntry;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncomeEntryRepository extends JpaRepository<IncomeEntry, UUID> {

    @Query("SELECT e FROM IncomeEntry e WHERE e.ownerId = :ownerId AND e.competence = :competence "
            + "AND e.deletedAt IS NULL ORDER BY e.occurredOn DESC, e.createdAt DESC")
    List<IncomeEntry> findActive(@Param("ownerId") UUID ownerId, @Param("competence") LocalDate competence);

    @Query("SELECT e FROM IncomeEntry e WHERE e.id = :id AND e.ownerId = :ownerId AND e.deletedAt IS NULL")
    Optional<IncomeEntry> findActiveById(@Param("id") UUID id, @Param("ownerId") UUID ownerId);

    @Query("""
        SELECT e FROM IncomeEntry e
        WHERE e.ownerId = :ownerId AND e.deletedAt IS NULL
          AND e.occurredOn BETWEEN :from AND :to
          AND (:filterText = false OR LOWER(e.description) LIKE :pattern ESCAPE '\\')
          AND (:hasAfter = false OR e.occurredOn < :afterDate
            OR (e.occurredOn = :afterDate AND (e.createdAt < :afterCreatedAt
              OR (e.createdAt = :afterCreatedAt AND e.id < :afterId))))
        ORDER BY e.occurredOn DESC, e.createdAt DESC, e.id DESC
        """)
    List<IncomeEntry> findTimeline(
            @Param("ownerId") UUID ownerId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("filterText") boolean filterText,
            @Param("pattern") String pattern,
            @Param("hasAfter") boolean hasAfter,
            @Param("afterDate") LocalDate afterDate,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterId") UUID afterId,
            org.springframework.data.domain.Pageable limit);

    /** Soma das rendas extras ativas do titular no período, com o mesmo filtro de texto do feed. */
    @Query("""
        SELECT COALESCE(SUM(e.amount), 0) FROM IncomeEntry e
        WHERE e.ownerId = :ownerId AND e.deletedAt IS NULL
          AND e.occurredOn BETWEEN :from AND :to
          AND (:filterText = false OR LOWER(e.description) LIKE :pattern ESCAPE '\\')
        """)
    java.math.BigDecimal sumTimeline(
            @Param("ownerId") UUID ownerId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("filterText") boolean filterText,
            @Param("pattern") String pattern);

    /** Feed por keyset: itens estritamente após a posição (nula = início), na ordem do feed. */
    default List<IncomeEntry> findTimeline(UUID ownerId, LocalDate from, LocalDate to, String pattern,
            LocalDate afterDate, Instant afterCreatedAt, UUID afterId, int limit) {
        boolean hasAfter = afterDate != null;
        return findTimeline(ownerId, from, to, pattern != null, pattern != null ? pattern : "", hasAfter,
                hasAfter ? afterDate : LocalDate.EPOCH, hasAfter ? afterCreatedAt : Instant.EPOCH,
                hasAfter ? afterId : new UUID(0, 0), PageRequest.of(0, limit));
    }
}
