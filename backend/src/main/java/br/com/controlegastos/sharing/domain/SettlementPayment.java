package br.com.controlegastos.sharing.domain;

import br.com.controlegastos.shared.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Recebimento registrado pelo credor: abate o saldo do pagador e do recebedor (ADR-0041). Não move dinheiro real. */
@Entity
@Table(name = "settlement_payment")
public class SettlementPayment {

    @Id
    private UUID id;

    @Column(name = "envelope_id", nullable = false)
    private UUID envelopeId;

    @Column(name = "payer_id", nullable = false)
    private UUID payerId;

    @Column(name = "receiver_id", nullable = false)
    private UUID receiverId;

    @Convert(converter = br.com.controlegastos.shared.money.MoneyJpaConverter.class)
    @Column(nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money amount;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    protected SettlementPayment() {
    }

    public SettlementPayment(UUID envelopeId, UUID payerId, UUID receiverId, Money amount, Instant now) {
        this.id = UUID.randomUUID();
        this.envelopeId = Objects.requireNonNull(envelopeId);
        this.payerId = Objects.requireNonNull(payerId);
        this.receiverId = Objects.requireNonNull(receiverId);
        this.amount = Objects.requireNonNull(amount);
        this.registeredAt = Objects.requireNonNull(now);
    }

    public UUID payerId() { return payerId; }
    public UUID receiverId() { return receiverId; }
    public Money amount() { return amount; }
    public Instant registeredAt() { return registeredAt; }
}
