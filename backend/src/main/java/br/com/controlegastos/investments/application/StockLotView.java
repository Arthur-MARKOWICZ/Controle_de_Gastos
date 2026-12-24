package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.StockLot;
import br.com.controlegastos.investments.domain.StockQuote;
import br.com.controlegastos.investments.domain.StockSale;
import br.com.controlegastos.shared.money.Money;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Lote com a última cotação do seu ticker, ou {@code null} se ainda não houver (ADR-0035), e as
 * vendas do titular naquele ticker (ADR-0053).
 */
public record StockLotView(StockLot lot, StockQuote quote, List<StockSale> sales) {

    static List<StockLotView> of(List<StockLot> lots, List<StockQuote> quotes, List<StockSale> sales) {
        Map<String, StockQuote> quoteByTicker = quotes.stream()
                .collect(Collectors.toMap(StockQuote::ticker, Function.identity()));
        Map<String, List<StockSale>> salesByTicker = sales.stream().collect(Collectors.groupingBy(StockSale::ticker));
        return lots.stream()
                .map(lot -> new StockLotView(lot, quoteByTicker.get(lot.ticker()),
                        salesByTicker.getOrDefault(lot.ticker(), List.of())))
                .toList();
    }

    public StockLotView(StockLot lot, StockQuote quote) {
        this(lot, quote, List.of());
    }

    /**
     * {@code quantidade × cotação}, ou {@code null} sem cotação ou em ticker com venda, em que o lote
     * deixa de representar o que ainda está em carteira. Também {@code null} se o produto passar do
     * limite de {@link Money}, para uma cotação extrema não derrubar a listagem.
     */
    public Money currentValue() {
        if (quote == null || !sales.isEmpty()) return null;
        try {
            return quote.price().multiply(lot.quantity());
        } catch (IllegalArgumentException beyondMoneyLimit) {
            return null;
        }
    }
}
