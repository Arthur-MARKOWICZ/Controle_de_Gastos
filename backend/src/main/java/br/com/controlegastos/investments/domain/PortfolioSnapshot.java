package br.com.controlegastos.investments.domain;

import br.com.controlegastos.shared.money.Money;
import java.time.YearMonth;

/** Custo e valor bruto da carteira num mês, por classe. */
public record PortfolioSnapshot(YearMonth month, boolean complete, Bucket fixedIncome, Bucket treasury,
                                Bucket savings, Bucket stocks, Bucket fiis, Bucket fiagros) {

    public record Bucket(Money cost, Money current) {

        public static final Bucket EMPTY = new Bucket(Money.zero(), Money.zero());

        public Bucket add(Money addedCost, Money addedCurrent) {
            return new Bucket(cost.add(addedCost), current.add(addedCurrent));
        }
    }
}
