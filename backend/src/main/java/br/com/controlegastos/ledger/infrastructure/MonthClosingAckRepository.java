package br.com.controlegastos.ledger.infrastructure;

import br.com.controlegastos.ledger.domain.MonthClosingAck;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonthClosingAckRepository extends JpaRepository<MonthClosingAck, MonthClosingAck.MonthClosingAckId> {

    boolean existsByOwnerIdAndMonth(UUID ownerId, String month);

    /** Fechamentos vistos no período, mais recentes primeiro; o cursor é aplicado em memória (no máximo um por mês). */
    @Query("""
        SELECT a FROM MonthClosingAck a
        WHERE a.ownerId = :ownerId AND a.seenAt >= :from AND a.seenAt < :to
          AND (:filterText = false OR LOWER(a.month) LIKE :pattern ESCAPE '\\')
        ORDER BY a.seenAt DESC
        """)
    List<MonthClosingAck> findTimeline(@Param("ownerId") UUID ownerId, @Param("from") Instant from, @Param("to") Instant to,
                                       @Param("filterText") boolean filterText, @Param("pattern") String pattern);
}
