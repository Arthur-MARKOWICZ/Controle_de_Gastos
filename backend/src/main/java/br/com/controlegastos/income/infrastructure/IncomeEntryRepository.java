package br.com.controlegastos.income.infrastructure;

import br.com.controlegastos.income.domain.IncomeEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncomeEntryRepository extends JpaRepository<IncomeEntry, UUID> {

    @Query("SELECT e FROM IncomeEntry e WHERE e.ownerId = :ownerId AND e.competence = :competence "
            + "AND e.deletedAt IS NULL ORDER BY e.occurredOn DESC, e.createdAt DESC")
    List<IncomeEntry> findActive(@Param("ownerId") UUID ownerId, @Param("competence") LocalDate competence);

    @Query("SELECT e FROM IncomeEntry e WHERE e.id = :id AND e.ownerId = :ownerId AND e.deletedAt IS NULL")
    Optional<IncomeEntry> findActiveById(@Param("id") UUID id, @Param("ownerId") UUID ownerId);
}
