package br.com.controlegastos.investments.infrastructure;

import br.com.controlegastos.investments.domain.StockSale;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockSaleRepository extends JpaRepository<StockSale, UUID> {

    @Query("SELECT s FROM StockSale s WHERE s.ownerId = :ownerId ORDER BY s.saleDate, s.ticker, s.createdAt")
    List<StockSale> findListing(@Param("ownerId") UUID ownerId);

    List<StockSale> findByOwnerIdAndTicker(UUID ownerId, String ticker);

    Optional<StockSale> findByIdAndOwnerId(UUID id, UUID ownerId);
}
