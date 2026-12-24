package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.StockLot;
import br.com.controlegastos.investments.domain.StockPosition;
import br.com.controlegastos.investments.domain.StockQuote;
import br.com.controlegastos.shared.money.Money;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Agrupa lotes por ticker, desconta as vendas e calcula preço médio (HALF_EVEN) e P&L.
 * O arredondamento fica só neste derivado (design D2).
 */
public final class StockPositionAggregator {

    private StockPositionAggregator() {
    }

    public static List<PortfolioStockPosition> aggregate(List<StockLotView> views) {
        Map<String, List<StockLotView>> byTicker = views.stream()
                .collect(Collectors.groupingBy(
                        view -> view.lot().ticker(),
                        LinkedHashMap::new,
                        Collectors.toList()));
        return byTicker.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> position(entry.getKey(), entry.getValue()))
                .filter(position -> position.quantity() > 0)
                .toList();
    }

    private static PortfolioStockPosition position(String ticker, List<StockLotView> views) {
        List<PortfolioStockLotDetail> lots = new ArrayList<>(views.size());
        StockQuote quote = views.getFirst().quote();
        for (StockLotView view : views) {
            StockLot lot = view.lot();
            Money currentValue = view.currentValue();
            Money pnl = currentValue == null ? null : currentValue.subtract(lot.acquisitionCost());
            lots.add(new PortfolioStockLotDetail(
                    lot.id(), lot.quantity(), lot.unitPrice(), lot.acquisitionCost(),
                    lot.purchaseDate(), currentValue, pnl));
        }
        StockPosition.Result net = StockPosition.replay(
                views.stream().map(StockLotView::lot).toList(), views.getFirst().sales());
        long quantity = net.quantity();
        Money acquisitionCost = net.acquisitionCost();
        Money averagePrice = net.averagePrice();
        Money currentValue = quotedValue(quote, quantity);
        Money pnl = currentValue == null ? null : currentValue.subtract(acquisitionCost);
        return new PortfolioStockPosition(
                ticker, quantity, averagePrice, acquisitionCost, currentValue, pnl,
                quote == null ? null : quote.quotedAt(), List.copyOf(lots));
    }

    private static Money quotedValue(StockQuote quote, long quantity) {
        if (quote == null || quantity == 0) return null;
        try {
            return quote.price().multiply(quantity);
        } catch (IllegalArgumentException beyondMoneyLimit) {
            return null;
        }
    }
}
