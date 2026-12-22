package br.com.controlegastos.sharing.infrastructure;

import br.com.controlegastos.sharing.domain.PendingExpense;
import br.com.controlegastos.sharing.domain.PendingStatus;
import java.util.List;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PendingExpenseRepository extends JpaRepository<PendingExpense, UUID> {

    List<PendingExpense> findByEnvelopeIdOrderByCreatedAtDesc(UUID envelopeId);

    int countByEnvelopeIdAndStatus(UUID envelopeId, PendingStatus status);

    List<PendingExpense> findByEnvelopeIdAndRequesterIdOrderByCreatedAtDesc(UUID envelopeId, UUID requesterId);

    List<PendingExpense> findByEnvelopeIdAndRequesterIdAndStatus(UUID envelopeId, UUID requesterId, PendingStatus status);

    /** Trava a linha até o fim da transação: decisões concorrentes se serializam e a segunda vê o status final. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PendingExpense p WHERE p.id = :id AND p.envelopeId = :envelopeId")
    java.util.Optional<PendingExpense> findForDecision(@Param("id") UUID id, @Param("envelopeId") UUID envelopeId);

    List<PendingExpense> findByEnvelopeIdAndRequesterIdAndStatusOrderByCreatedAtAsc(
            UUID envelopeId, UUID requesterId, PendingStatus status);
}
