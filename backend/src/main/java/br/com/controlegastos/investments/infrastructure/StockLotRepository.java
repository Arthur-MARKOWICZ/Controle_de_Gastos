package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.StockLot;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockLotRepository extends JpaRepository<StockLot, UUID> {

    @Query("SELECT l FROM StockLot l WHERE l.ownerId = :ownerId ORDER BY l.purchaseDate, l.ticker, l.createdAt")
    List<StockLot> findListing(@Param("ownerId") UUID ownerId);

    /** Lock até o fim da transação (mesmo padrão de identity). */
    @Query(value = "SELECT COUNT(*) FROM (SELECT pg_advisory_xact_lock(hashtext(:key))) AS acquired", nativeQuery = true)
    long lockImport(@Param("key") String key);

    List<StockLot> findByOwnerIdAndTicker(UUID ownerId, String ticker);

    Optional<StockLot> findByIdAndOwnerId(UUID id, UUID ownerId);
}
