package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Posição de um ticker de um titular, reproduzindo compras e vendas em ordem de data
 * (compras antes das vendas do mesmo dia). O custo corrente fica em alta precisão e é
 * arredondado só na saída (ADR-0053).
 */
public final class StockPosition {

    private static final MathContext PRECISION = MathContext.DECIMAL128;

    private StockPosition() {
    }

    public record SaleResult(Money averagePrice, Money realizedResult) {
    }

    public record Result(long quantity, Money acquisitionCost, Money averagePrice, Map<UUID, SaleResult> sales) {
    }

    public static Result replay(List<StockLot> lots, List<StockSale> sales) {
        var purchases = lots.stream().sorted(Comparator.comparing(StockLot::purchaseDate)).toList();
        var ordered = sales.stream()
                .sorted(Comparator.comparing(StockSale::saleDate).thenComparing(StockSale::createdAt)).toList();
        long quantity = 0;
        BigDecimal cost = BigDecimal.ZERO;
        int next = 0;
        Map<UUID, SaleResult> results = new HashMap<>();
        for (StockSale sale : ordered) {
            while (next < purchases.size() && !purchases.get(next).purchaseDate().isAfter(sale.saleDate())) {
                StockLot lot = purchases.get(next++);
                quantity = Math.addExact(quantity, lot.quantity());
                cost = cost.add(lot.acquisitionCost().amount());
            }
            if (sale.quantity() > quantity) throw new InsufficientPositionException();
            BigDecimal held = BigDecimal.valueOf(quantity);
            BigDecimal sold = BigDecimal.valueOf(sale.quantity());
            // q × (preço − custo/quantidade), dividindo só no fim
            BigDecimal realized = sold.multiply(sale.unitPrice().amount().multiply(held).subtract(cost))
                    .divide(held, PRECISION);
            results.put(sale.id(), new SaleResult(money(cost.divide(held, PRECISION)), money(realized)));
            quantity -= sale.quantity();
            cost = cost.multiply(BigDecimal.valueOf(quantity)).divide(held, PRECISION);
        }
        for (StockLot lot : purchases.subList(next, purchases.size())) {
            quantity = Math.addExact(quantity, lot.quantity());
            cost = cost.add(lot.acquisitionCost().amount());
        }
        Money average = quantity == 0 ? Money.zero()
                : money(cost.divide(BigDecimal.valueOf(quantity), PRECISION));
        return new Result(quantity, money(cost), average, results);
    }

    private static Money money(BigDecimal value) {
        return Money.brl(value.setScale(Money.SCALE, RoundingMode.HALF_EVEN));
    }
}
