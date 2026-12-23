package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.IncomeTaxRules;
import br.com.controlegastos.investments.domain.IncomeTaxRules.Taxes;
import br.com.controlegastos.investments.domain.TreasuryPrice;
import br.com.controlegastos.investments.domain.TreasuryPosition;
import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;

/** Posição do Tesouro ao preço de resgate; valor, data, P&L e impostos nulos sem preço. */
public record TreasuryPositionView(TreasuryPosition position, Money currentValue, LocalDate priceDate,
                                   Money pnl, Taxes taxes) {

    static TreasuryPositionView of(TreasuryPosition position, TreasuryPrice price, LocalDate today) {
        if (price == null) return new TreasuryPositionView(position, null, null, null, null);
        Money value;
        try {
            value = position.times(price.sellPrice());
        } catch (IllegalArgumentException beyondMoneyLimit) {
            return new TreasuryPositionView(position, null, null, null, null);
        }
        Money pnl = value.subtract(position.cost());
        long days = IncomeTaxRules.holdingDays(position.purchaseDate(), today, position.maturityDate());
        return new TreasuryPositionView(position, value, price.priceDate(), pnl,
                IncomeTaxRules.fixedIncome(pnl, days));
    }
}
