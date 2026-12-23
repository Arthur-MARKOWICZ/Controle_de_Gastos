package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.FixedIncomeProduct;
import br.com.controlegastos.investments.domain.IncomeTaxRules.Taxes;
import br.com.controlegastos.investments.domain.Indexer;
import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.util.UUID;

/** Posição de CDB no resumo: indexador, principal, estimado e P&L. */
public record PortfolioCdbPosition(
        UUID id,
        Money principal,
        Indexer indexer,
        BigDecimal cdiPercent,
        Money estimatedValue,
        Money pnl,
        FixedIncomeProduct product,
        Taxes taxes) {
}
