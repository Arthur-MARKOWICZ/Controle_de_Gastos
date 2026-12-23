package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.SavingsDeposit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SavingsDepositRepository extends JpaRepository<SavingsDeposit, UUID> {

    @Query("SELECT e FROM SavingsDeposit e WHERE e.ownerId = :ownerId ORDER BY e.depositDate, e.createdAt")
    List<SavingsDeposit> findListing(@Param("ownerId") UUID ownerId);

    Optional<SavingsDeposit> findByIdAndOwnerId(UUID id, UUID ownerId);
}
