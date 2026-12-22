package br.com.controlegastos.sharing.application;

import br.com.controlegastos.shared.money.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Divide um valor em partes proporcionais aos pesos, em duas casas, com soma exatamente igual ao valor. */
public final class SplitCalculator {

    private SplitCalculator() {
    }

    /** Cada parte é arredondada para baixo; o resto de centavos vai ao maior peso (empate: primeiro inserido). */
    public static Map<UUID, Money> allocate(Money target, Map<UUID, Money> weights) {
        BigDecimal totalWeight = weights.values().stream().map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (weights.isEmpty() || totalWeight.signum() <= 0) {
            throw new IllegalArgumentException("A soma dos pesos deve ser positiva");
        }
        Map<UUID, Money> shares = new LinkedHashMap<>();
        Money allocated = Money.zero();
        UUID largest = null;
        for (Map.Entry<UUID, Money> weight : weights.entrySet()) {
            Money share = Money.brl(target.amount().multiply(weight.getValue().amount())
                    .divide(totalWeight, Money.SCALE, RoundingMode.DOWN));
            shares.put(weight.getKey(), share);
            allocated = allocated.add(share);
            if (largest == null || weight.getValue().compareTo(weights.get(largest)) > 0) largest = weight.getKey();
        }
        shares.merge(largest, target.subtract(allocated), Money::add);
        return shares;
    }
}
