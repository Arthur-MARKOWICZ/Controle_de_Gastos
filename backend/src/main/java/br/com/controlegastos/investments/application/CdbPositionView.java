package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.CdbPosition;
import br.com.controlegastos.investments.domain.CdiRates;
import br.com.controlegastos.investments.domain.FixedIncomeProduct;
import br.com.controlegastos.investments.domain.IncomeTaxRules;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;

/** Posição de CDB com o estimado recalculado na data de referência. */
public record CdbPositionView(CdbPosition position, Money estimatedValue) {

    public static CdbPositionView of(CdbPosition position, LocalDate today, CdiRates rates) {
        return new CdbPositionView(position, position.estimatedValue(today, rates));
    }

    /** Impostos estimados para resgate em {@code today}. */
    public IncomeTaxRules.Taxes taxes(LocalDate today) {
        Money yield = estimatedValue.subtract(position.principal());
        return position.product() == FixedIncomeProduct.CDB
                ? IncomeTaxRules.fixedIncome(yield,
                        IncomeTaxRules.holdingDays(position.startDate(), today, position.maturityDate()))
                : IncomeTaxRules.lciLca(yield, position.startDate());
    }
}
