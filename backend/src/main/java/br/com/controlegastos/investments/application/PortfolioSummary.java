package br.com.controlegastos.investments.application;

import br.com.controlegastos.shared.money.Money;
import java.util.List;

/** Resumo da carteira do titular. {@code totalNet} é nulo sem acesso premium. */
public record PortfolioSummary(
        boolean complete,
        Money totalCost,
        Money totalCurrent,
        Money totalPnl,
        Money totalNet,
        Money totalIncome,
        List<PortfolioStockPosition> stocks,
        List<PortfolioStockPosition> fiis,
        List<PortfolioStockPosition> fiagros,
        List<PortfolioCdbPosition> cdbs,
        List<TreasuryPositionView> treasuries,
        List<SavingsDepositView> savings) {
}
