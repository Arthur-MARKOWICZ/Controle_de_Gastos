package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.shared.money.MoneyJpaConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Compra de um título do Tesouro Direto do titular. */
@Entity
@Table(name = "treasury_position")
public class TreasuryPosition {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private TreasuryType type;

    @Column(name = "maturity_date", nullable = false)
    private LocalDate maturityDate;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal quantity;

    @Convert(converter = MoneyJpaConverter.class)
    @Column(name = "unit_price", nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money unitPrice;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TreasuryPosition() {
    }

    public static TreasuryPosition register(UUID ownerId, TreasuryType type, LocalDate maturityDate,
                                            BigDecimal quantity, Money unitPrice, LocalDate purchaseDate,
                                            LocalDate today, Instant now) {
        if (quantity.signum() <= 0 || quantity.scale() > 2) {
            throw new IllegalArgumentException("A quantidade deve ser positiva, com até duas casas");
        }
        if (unitPrice.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O preço unitário deve ser maior que zero");
        }
        if (purchaseDate.isAfter(today)) throw new IllegalArgumentException("A data da compra não pode ser futura");
        TreasuryPosition position = new TreasuryPosition();
        position.id = UUID.randomUUID();
        position.ownerId = ownerId;
        position.type = type;
        position.maturityDate = maturityDate;
        position.quantity = quantity.setScale(2);
        position.unitPrice = unitPrice;
        position.purchaseDate = purchaseDate;
        position.createdAt = now;
        position.cost(); // recusa custo acima do limite de Money antes de gravar
        return position;
    }

    public Money cost() {
        return times(unitPrice);
    }

    /** Quantidade × preço, HALF_EVEN a duas casas. */
    public Money times(Money price) {
        return Money.brl(price.amount().multiply(quantity).setScale(Money.SCALE, RoundingMode.HALF_EVEN));
    }

    public UUID id() {
        return id;
    }

    public TreasuryType type() {
        return type;
    }

    public LocalDate maturityDate() {
        return maturityDate;
    }

    public BigDecimal quantity() {
        return quantity;
    }

    public Money unitPrice() {
        return unitPrice;
    }

    public LocalDate purchaseDate() {
        return purchaseDate;
    }
}
