package br.com.controlegastos.investments.application;

import br.com.controlegastos.investments.domain.TreasuryPrice;
import java.util.Collection;

public sealed interface TreasuryPriceResult {

    record Available(Collection<TreasuryPrice> prices) implements TreasuryPriceResult {
    }

    record Unavailable(String code) implements TreasuryPriceResult {
    }
}
