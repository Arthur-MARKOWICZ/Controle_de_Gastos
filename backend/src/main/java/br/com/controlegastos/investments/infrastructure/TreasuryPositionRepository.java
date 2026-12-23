package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.TreasuryPosition;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TreasuryPositionRepository extends JpaRepository<TreasuryPosition, UUID> {

    @Query("SELECT e FROM TreasuryPosition e WHERE e.ownerId = :ownerId ORDER BY e.purchaseDate, e.createdAt")
    List<TreasuryPosition> findListing(@Param("ownerId") UUID ownerId);

    Optional<TreasuryPosition> findByIdAndOwnerId(UUID id, UUID ownerId);
}
