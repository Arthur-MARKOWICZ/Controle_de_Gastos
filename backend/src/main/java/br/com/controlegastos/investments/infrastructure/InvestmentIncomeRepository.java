package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.InvestmentIncome;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvestmentIncomeRepository extends JpaRepository<InvestmentIncome, UUID> {

    @Query("SELECT e FROM InvestmentIncome e WHERE e.ownerId = :ownerId ORDER BY e.paymentDate, e.createdAt")
    List<InvestmentIncome> findListing(@Param("ownerId") UUID ownerId);

    Optional<InvestmentIncome> findByIdAndOwnerId(UUID id, UUID ownerId);
}
