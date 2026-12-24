package br.com.controlegastos.business.infrastructure;

import br.com.controlegastos.business.domain.BusinessRevenue;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusinessRevenueRepository extends JpaRepository<BusinessRevenue, UUID> {

    @Query("""
            select r from BusinessRevenue r
            where r.ownerId = :ownerId and r.removedAt is null and r.receivedOn between :from and :to
            order by r.receivedOn desc, r.createdAt desc
            """)
    List<BusinessRevenue> findActive(@Param("ownerId") UUID ownerId, @Param("from") LocalDate from,
                                     @Param("to") LocalDate to);

    @Query("select r from BusinessRevenue r where r.id = :id and r.ownerId = :ownerId and r.removedAt is null")
    Optional<BusinessRevenue> findActiveById(@Param("id") UUID id, @Param("ownerId") UUID ownerId);
}
