package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.AssetType;
import br.com.controlegastos.investments.domain.IncomeTaxRules.Taxes;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Monta o {@link PortfolioSummary} a partir das posições já lidas (design D3). */
public final class PortfolioSummaryAssembler {

    private PortfolioSummaryAssembler() {
    }

    /** Só o bruto. */
    public static PortfolioSummary assemble(List<StockLotView> stockViews, List<CdbPositionView> cdbViews) {
        return assemble(stockViews, cdbViews, List.of(), List.of(), Money.zero(), null);
    }

    /** {@code netOn} é a data do líquido estimado, ou nula quando o líquido não é devolvido. */
    public static PortfolioSummary assemble(List<StockLotView> stockViews, List<CdbPositionView> cdbViews,
                                            List<TreasuryPositionView> treasuries, List<SavingsDepositView> savings,
                                            Money totalIncome, LocalDate netOn) {
        List<PortfolioStockPosition> stocks = positions(stockViews, AssetType.STOCK);
        List<PortfolioStockPosition> fiis = positions(stockViews, AssetType.FII);
        List<PortfolioStockPosition> fiagros = positions(stockViews, AssetType.FIAGRO);
        List<PortfolioCdbPosition> cdbs = cdbViews.stream().map(view -> cdb(view, netOn)).toList();

        Totals totals = new Totals();
        stocks.forEach(s -> totals.add(s.acquisitionCost(), s.currentValue(), Taxes.NONE));
        fiis.forEach(f -> totals.add(f.acquisitionCost(), f.currentValue(), Taxes.NONE));
        fiagros.forEach(f -> totals.add(f.acquisitionCost(), f.currentValue(), Taxes.NONE));
        cdbs.forEach(c -> totals.add(c.principal(), c.estimatedValue(), c.taxes()));
        treasuries.forEach(t -> totals.add(t.position().cost(), t.currentValue(), t.taxes()));
        savings.forEach(s -> totals.add(s.deposit().amount(), s.balance(), Taxes.NONE));

        return new PortfolioSummary(totals.complete, totals.cost, totals.current,
                totals.current.subtract(totals.cost),
                netOn == null ? null : totals.current.subtract(totals.tax),
                totalIncome, stocks, fiis, fiagros, cdbs, treasuries, savings);
    }

    /** Posições sem valor atual ficam fora dos totais e tornam o resumo parcial. */
    private static final class Totals {
        private Money cost = Money.zero();
        private Money current = Money.zero();
        private Money tax = Money.zero();
        private boolean complete = true;

        private void add(Money addedCost, Money value, Taxes taxes) {
            if (value == null) {
                complete = false;
                return;
            }
            cost = cost.add(addedCost);
            current = current.add(value);
            if (taxes != null) tax = tax.add(taxes.total());
        }
    }

    private static List<PortfolioStockPosition> positions(List<StockLotView> views, AssetType type) {
        // Ticker com venda fica inteiro na classe do primeiro lote, para a venda abater um grupo só.
        Map<String, AssetType> firstClass = views.stream().collect(Collectors.toMap(
                view -> view.lot().ticker(), view -> view.lot().assetType(), (first, later) -> first));
        return StockPositionAggregator.aggregate(views.stream()
                .filter(view -> (view.sales().isEmpty()
                        ? view.lot().assetType() : firstClass.get(view.lot().ticker())) == type)
                .toList());
    }

    private static PortfolioCdbPosition cdb(CdbPositionView view, LocalDate netOn) {
        Money estimated = view.estimatedValue();
        Money principal = view.position().principal();
        return new PortfolioCdbPosition(
                view.position().id(), principal, view.position().indexer(), view.position().cdiPercent(),
                estimated, estimated.subtract(principal), view.position().product(),
                netOn == null ? null : view.taxes(netOn));
    }
}
