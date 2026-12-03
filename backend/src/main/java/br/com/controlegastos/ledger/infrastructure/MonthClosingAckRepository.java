package br.com.controlegastos.ledger.infrastructure;

import br.com.controlegastos.ledger.domain.MonthClosingAck;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MonthClosingAckRepository extends JpaRepository<MonthClosingAck, MonthClosingAck.MonthClosingAckId> {

    boolean existsByOwnerIdAndMonth(UUID ownerId, String month);
}
