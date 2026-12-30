package br.com.controlegastos.notifications.infrastructure;

import br.com.controlegastos.notifications.domain.InAppAlert;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InAppAlertRepository extends JpaRepository<InAppAlert, UUID> {

    @Query("""
            select a from InAppAlert a
            where a.ownerId = :ownerId
              and a.envelopeId = :envelopeId
              and a.referenceMonth = :referenceMonth
              and a.type = br.com.controlegastos.notifications.domain.AlertType.NEGATIVE_BALANCE
              and a.dismissedAt is null
              and a.resolvedAt is null
            """)
    Optional<InAppAlert> findActiveNegative(
            @Param("ownerId") UUID ownerId,
            @Param("envelopeId") UUID envelopeId,
            @Param("referenceMonth") LocalDate referenceMonth
    );

    @Query("""
            select a from InAppAlert a
            where a.ownerId = :ownerId
              and a.dismissedAt is null
              and a.resolvedAt is null
            order by a.createdAt desc
            """)
    List<InAppAlert> findActiveByOwner(@Param("ownerId") UUID ownerId);

    /** Idempotente por conta a pagar e vencimento (índice único parcial), mesmo após dispensa. */
    @Modifying
    @Query(value = """
            INSERT INTO in_app_alert (id, owner_id, envelope_id, envelope_name, envelope_purpose, alert_type, reference_month,
                                      created_at, source_id, due_date)
            VALUES (:id, :ownerId, :envelopeId, :envelopeName, :envelopePurpose, 'BILL_DUE', :referenceMonth, :createdAt,
                    :sourceId, :dueDate)
            ON CONFLICT (source_id, due_date) WHERE alert_type = 'BILL_DUE' DO NOTHING
            """, nativeQuery = true)
    int insertBillDue(@Param("id") UUID id, @Param("ownerId") UUID ownerId, @Param("envelopeId") UUID envelopeId,
                      @Param("envelopeName") String envelopeName, @Param("envelopePurpose") String envelopePurpose,
                      @Param("referenceMonth") LocalDate referenceMonth,
                      @Param("createdAt") Instant createdAt, @Param("sourceId") UUID sourceId,
                      @Param("dueDate") LocalDate dueDate);

    /** Alerta sem verba do negócio: único por vencimento e faixa (índices parciais), mesmo após dispensa. */
    @Modifying
    @Query(value = """
            INSERT INTO in_app_alert (id, owner_id, alert_type, reference_month, created_at, due_date, threshold)
            VALUES (:id, :ownerId, :type, :referenceMonth, :createdAt, :dueDate, :threshold)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertBusiness(@Param("id") UUID id, @Param("ownerId") UUID ownerId, @Param("type") String type,
                       @Param("referenceMonth") LocalDate referenceMonth, @Param("createdAt") Instant createdAt,
                       @Param("dueDate") LocalDate dueDate, @Param("threshold") Integer threshold);
}
