package br.com.controlegastos.sharing.infrastructure;

import br.com.controlegastos.sharing.domain.SettlementPayment;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementPaymentRepository extends JpaRepository<SettlementPayment, UUID> {

    /** Recebimentos registrados antes do fim do período (inclusive os anteriores ao início). */
    List<SettlementPayment> findByEnvelopeIdAndRegisteredAtLessThan(UUID envelopeId, Instant toExclusive);

    List<SettlementPayment> findByEnvelopeId(UUID envelopeId);
}
