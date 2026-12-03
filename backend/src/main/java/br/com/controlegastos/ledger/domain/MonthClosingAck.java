package br.com.controlegastos.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Acknowledgement idempotente do ritual de fechamento (ADR-0036). Sem valores monetários. */
@Entity
@Table(name = "month_closing_ack")
@IdClass(MonthClosingAck.MonthClosingAckId.class)
public class MonthClosingAck {

    @Id
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "month", nullable = false, length = 7)
    private String month;

    @Column(name = "seen_at", nullable = false)
    private Instant seenAt;

    protected MonthClosingAck() {
    }

    public MonthClosingAck(UUID ownerId, String month, Instant seenAt) {
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.month = Objects.requireNonNull(month, "month");
        this.seenAt = Objects.requireNonNull(seenAt, "seenAt");
    }

    public UUID ownerId() {
        return ownerId;
    }

    public String month() {
        return month;
    }

    public Instant seenAt() {
        return seenAt;
    }

    public static final class MonthClosingAckId implements Serializable {
        private UUID ownerId;
        private String month;

        public MonthClosingAckId() {
        }

        public MonthClosingAckId(UUID ownerId, String month) {
            this.ownerId = ownerId;
            this.month = month;
        }

        @Override
        public boolean equals(Object candidate) {
            return candidate instanceof MonthClosingAckId other
                    && Objects.equals(ownerId, other.ownerId)
                    && Objects.equals(month, other.month);
        }

        @Override
        public int hashCode() {
            return Objects.hash(ownerId, month);
        }
    }
}
