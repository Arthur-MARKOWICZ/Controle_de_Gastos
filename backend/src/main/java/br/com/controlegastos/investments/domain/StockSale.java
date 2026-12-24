package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import br.com.controlegastos.shared.money.MoneyJpaConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Uma venda de ativo da B3 registrada à mão pelo titular (ADR-0053). Não gera lançamento. */
@Entity
@Table(name = "stock_sale")
public class StockSale {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(nullable = false, length = 6)
    private String ticker;

    @Column(nullable = false)
    private long quantity;

    @Convert(converter = MoneyJpaConverter.class)
    @Column(name = "unit_price", nullable = false, precision = Money.PRECISION, scale = Money.SCALE)
    private Money unitPrice;

    @Column(name = "sale_date", nullable = false)
    private LocalDate saleDate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected StockSale() {
    }

    /**
     * @param today data atual em America/Sao_Paulo; a venda não pode ser posterior a ela
     */
    public static StockSale register(UUID ownerId, B3Ticker ticker, long quantity, Money unitPrice,
                                     LocalDate saleDate, LocalDate today, Instant now) {
        Objects.requireNonNull(ownerId, "O titular é obrigatório");
        Objects.requireNonNull(ticker, "O ticker é obrigatório");
        if (quantity <= 0) throw new IllegalArgumentException("A quantidade deve ser maior que zero");
        if (unitPrice == null || unitPrice.compareTo(Money.zero()) <= 0) {
            throw new IllegalArgumentException("O preço unitário deve ser maior que zero");
        }
        if (saleDate == null || saleDate.isAfter(today)) {
            throw new IllegalArgumentException("A data da venda não pode ser futura");
        }
        unitPrice.multiply(quantity); // recusa valor acima do limite de Money antes de gravar
        StockSale sale = new StockSale();
        sale.id = UUID.randomUUID();
        sale.ownerId = ownerId;
        sale.ticker = ticker.value();
        sale.quantity = quantity;
        sale.unitPrice = unitPrice;
        sale.saleDate = saleDate;
        sale.createdAt = Objects.requireNonNull(now);
        return sale;
    }

    public UUID id() {
        return id;
    }

    public String ticker() {
        return ticker;
    }

    public long quantity() {
        return quantity;
    }

    public Money unitPrice() {
        return unitPrice;
    }

    public Money grossValue() {
        return unitPrice.multiply(quantity);
    }

    public LocalDate saleDate() {
        return saleDate;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
